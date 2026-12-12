# ADR 0018: Transactional outbox relay with mini transactions, bounded retries and a DEAD state

- Status: accepted
- Date: 2026-12-12
- Implements: the outbox part of the round 5 brief (`docs/next/multi-instance-hardening-brief.md`,
  "Outbox: schema" and "Outbox: relay algorithm", both frozen).
- Supersedes: the relay description of ARCHITECTURE.md section 7 before round 5 and every earlier
  ADR text that describes the relay (advisory-lock election, send inside the transaction).
  ADR 0001's sentence that called the relay's Kafka send "the one deliberate exception" is
  withdrawn (Agent 2 amends ADR 0001 and writes ADR 0019 on database-level coordination).

## Context

The relay in `libs/outbox` (`OutboxRelay.relayOnce()`) ran each pass in **one** database
transaction: it took a per-service advisory lock (`outbox-relay:<producer>`), selected the oldest
unpublished rows `FOR UPDATE`, sent them one by one with `kafkaTemplate.send(...).get(timeout)`
**inside the open transaction**, and on the first failure recorded the error and stopped the batch.

That had four problems once services run as several replicas:

1. A database transaction and row locks were held across network I/O (up to `send-timeout` per
   row, 100 rows per batch). A slow broker turned into long-held connections and locks.
2. Only one replica could relay (the advisory lock elected it); the others idled.
3. A failing row was retried on every poll (500 ms) forever: no backoff, no limit, no terminal
   state. One poison event stopped every later event of the service, not just of its aggregate.
4. Nothing distinguished "waiting", "published" and "given up"; a human could not see stuck rows.

## Decision

Rules R2 ("no network call inside a database transaction") and R3 ("every retry is bounded and
spread out") of the brief apply to the relay without exception.

### Schema

Every service with an `outbox_event` table gets the same migration `V<n>__outbox_relay_state.sql`
(auth V4, player V2, wallet V3, world V4, home-view V6, network V5, fleet V3):

```sql
ALTER TABLE outbox_event
    ADD COLUMN status          VARCHAR(10) NOT NULL DEFAULT 'PENDING',
    ADD COLUMN next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    ADD COLUMN locked_until    TIMESTAMPTZ,
    ADD COLUMN lock_token      UUID,
    ADD COLUMN dead_at         TIMESTAMPTZ,
    ADD CONSTRAINT ck_outbox_status CHECK (status IN ('PENDING', 'PUBLISHED', 'DEAD'));
UPDATE outbox_event SET status = 'PUBLISHED' WHERE published_at IS NOT NULL;
DROP INDEX ix_outbox_unpublished;
CREATE INDEX ix_outbox_due ON outbox_event (next_attempt_at, occurred_at, id) WHERE status = 'PENDING';
CREATE INDEX ix_outbox_aggregate_pending ON outbox_event (aggregate_type, aggregate_id, occurred_at, id) WHERE status = 'PENDING';
CREATE INDEX ix_outbox_published ON outbox_event (published_at) WHERE status = 'PUBLISHED';
```

States: `PENDING` (waiting, or in flight under a lease) → `PUBLISHED` (acknowledged by Kafka) or
→ `DEAD` (gave up after `max-attempts`).

### Algorithm (one tick)

All SQL lives in `JpaOutboxStore` (native queries through the `EntityManager`, allowed for
infrastructure by ARCHITECTURE.md section 9). Each of its methods is one statement in its own
`REQUIRES_NEW` transaction that commits before the method returns.

1. **Reap** (mini transaction): `PENDING` rows with `locked_until < now` and
   `attempts >= max-attempts` become `DEAD` (`last_error` defaults to
   `lease expired after max attempts`): their replica died mid-send on the last attempt.
2. **Claim** (mini transaction, one `UPDATE … WHERE id IN (SELECT … FOR UPDATE SKIP LOCKED)
   RETURNING …`): due rows (`PENDING`, `next_attempt_at <= now`, no live lease,
   `attempts < max-attempts`) for which **no earlier `PENDING` row of the same aggregate exists**,
   oldest first, at most `batch-size − in flight`. They get `locked_until = now + lease-duration`,
   `lock_token` = a fresh UUID for this tick, `attempts + 1`. Commit: nothing is held any more.
3. **Send** (no transaction; `relayOnce()` refuses to run if one is active):
   `kafkaTemplate.send(record)` without `get()`, `orTimeout(send-timeout)`, and the result handed
   to a callback with `whenCompleteAsync(callback, callbackExecutor)`: a fixed pool of
   `callback-threads`, so the Kafka producer I/O thread never runs database code. A row whose
   lease could end before its send finishes (`now > locked_until − send-timeout`) is not sent and
   counts as a failed attempt.
4. **Success callback** (mini transaction): `status = 'PUBLISHED'`, `published_at = now`, lease
   and error cleared, `WHERE id = :id AND lock_token = :token AND status = 'PENDING'`.
5. **Failure callback** (mini transaction, same `WHERE`): on the last attempt `status = 'DEAD'`,
   `dead_at = now`; otherwise `next_attempt_at = now + backoff(attempts)`. Both store `last_error`
   (at most 2000 characters) and clear the lease.
6. **Fencing**: a callback that updates 0 rows lost its lease (another replica re-claimed the
   row). It logs a WARN and changes nothing.
7. **Cleanup** (own mini transaction per batch, every `cleanup-interval`): deletes at most
   `batch-size` `PUBLISHED` rows older than `retention` (`… ORDER BY published_at LIMIT :n FOR
   UPDATE SKIP LOCKED`), one more batch after each tick while batches come back full. `DEAD` rows
   are never cleaned up.
8. **Wake**: when a callback publishes a row, the local scheduler thread runs its next tick at
   once instead of sleeping, so the next event of the same aggregate is not delayed by the poll
   interval. Local latency optimisation only.

The scheduler (`OutboxRelayScheduler`, `SmartLifecycle`, one thread per instance) sleeps
`poll-interval × random(1.0 … 1.5)` between ticks so replicas drift apart, and on stop waits for
callbacks in flight. The advisory lock `outbox-relay:<producer>` is gone: every replica relays.

### Backoff

After failed attempt `n` (1-based): `d = min(backoff-max, backoff-initial × multiplier^(n−1))`,
wait = `d/2 + random(0 … d/2)` (equal jitter). `Clock` and `RandomGenerator` are injected.
With the defaults (2 s, ×2, max 5 min, 10 attempts) a row is given up after about 20 minutes.

### Configuration (`outbox.relay.*`, defaults in `OutboxProperties`)

| property | default | |
|---|---|---|
| `poll-interval` | 500ms | |
| `batch-size` | 100 | rows per claim; also the bound on sends in flight |
| `send-timeout` | 10s | |
| `lease-duration` | 30s | must be larger than `send-timeout` (checked at startup) |
| `max-attempts` | 10 | |
| `backoff-initial` / `backoff-multiplier` / `backoff-max` | 2s / 2.0 / 5m | |
| `callback-threads` | 4 | |
| `retention` / `cleanup-interval` | 7d / 1h | `PUBLISHED` rows only |

Producer settings applied by the auto-configuration **only where the service set nothing**:
`acks=all`, `enable.idempotence=true`, `request.timeout.ms` and `max.block.ms` at most
`send-timeout`, `delivery.timeout.ms = lease-duration − 1 s`.

### Observability

Micrometer, when a `MeterRegistry` bean exists: counters `outbox.claimed`, `outbox.published`,
`outbox.failed` (every failed attempt), `outbox.dead`, and the gauge
`outbox.pending.oldest.age.seconds`, all tagged `producer`. Every transition to `DEAD` logs a WARN
with event id, event type, attempts and error.

## Consequences

- **Delivery stays at-least-once.** A send that timed out may still reach the broker; a replica
  whose lease expired may have published the event that another replica publishes again. Consumers
  already de-duplicate by `eventId` through their inbox (`processed_event`); nothing changes there.
- **Per-aggregate ordering**: at most one row per aggregate is in flight, and a row is only claimed
  when every earlier row of its aggregate is no longer `PENDING`. An earlier row waiting for its
  backoff holds back its successors (as before, but now only within its aggregate; other aggregates
  keep flowing). A `DEAD` row no longer holds them back: its successors are published after it,
  so a consumer may see event *n+1* without ever seeing event *n*. That is the price of not
  blocking an aggregate forever; the `DEAD` row is visible to a human.
- **Many replicas** relay concurrently; `SKIP LOCKED` and the lease keep them on disjoint rows,
  and the token fences late callbacks.
- **No transaction is open during Kafka I/O**; the database only sees short statements.
- **DEAD rows are kept** with `last_error` and `dead_at`. Find them with
  `SELECT id, event_type, attempts, last_error, dead_at FROM outbox_event WHERE status = 'DEAD';`
  and, once the cause is fixed, **re-queue one** with:

  ```sql
  UPDATE outbox_event SET status='PENDING', attempts=0, next_attempt_at=now(), dead_at=NULL WHERE id='<event id>';
  ```

  (Re-queueing a row while a later row of the same aggregate is already published re-orders that
  aggregate for consumers; check before re-queueing.)
- `OutboxEventEntity` only inserts rows; every relay-state change is a fenced native statement.
- Each service's `application.yml` currently sets `delivery.timeout.ms: 30000`, equal to the
  default lease rather than below it. Correctness does not depend on it (the callback runs after
  `send-timeout` through `orTimeout`), but 25000 would match the brief; left to the owners of
  those files.

## Alternatives considered

- **Keep one relay per service (advisory lock) but move the send out of the transaction.** Simpler,
  but a dead or slow leader still stalls everything and failover depends on lock timing.
- **Kafka transactions / exactly-once.** Needs a transactional producer and `read_committed`
  consumers everywhere, and still cannot make the database update and the send atomic. The inbox
  already gives effectively-once processing.
- **Debezium (CDC)**: still the upgrade path (the table shape is compatible); not needed yet.
