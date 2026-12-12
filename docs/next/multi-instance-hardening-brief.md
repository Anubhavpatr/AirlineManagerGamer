# Brief: multi-instance hardening (round 5)

Copy to `docs/next/multi-instance-hardening-brief.md`. This is the **frozen contract** for round 5. Nothing here comes from the game sources: it is engineering design ("our design"). Agent 4 checks the merged code against it field by field.

## Why

Every service may run as several replicas. Today the following does not hold up:

1. `OutboxRelay.relayOnce()` runs in ONE transaction: it takes a per-service advisory lock, selects rows `FOR UPDATE`, sends each to Kafka **synchronously inside the open transaction** (`send(...).get(timeout)`), and on the first failure stops the batch. Result: a DB transaction and row locks are held across network I/O; only one replica can relay; a failing row is retried on every poll (500 ms) forever, with no backoff and no limit (hammering).
2. `@Scheduled` jobs (`PaymentTimeoutJob` in network and fleet, `WornOutAircraftJob` in fleet) run on every replica and list rows without claiming them.
3. Nothing stops a future change from calling another service inside a transaction. ADR 0001 even states the relay's Kafka send as "the one deliberate exception". That exception is withdrawn.
4. No `lock_timeout`, so a stuck lock holder can pile up waiting connections.

Audit result for the rest (so agents do not re-discover it): `OpenRouteService`, `BuyHubService`, `RequestAuditService`, `QuoteRouteService`, `AssignAircraftService` and `GetHubsService.quote` already call the world ACL **outside** a transaction. Existing-row aggregates already use `PESSIMISTIC_WRITE`; home-view projections and the "does not exist yet" cases already use `pg_advisory_xact_lock`. Those are already database-level and stay, but must be inventoried and enforced (rules below). The ACL caches (`WorldAirportCatalogue`, `WorldRunwayCategories`) hold immutable reference data only; they are per-instance caches, not coordination, and may stay.

## Rules (the standard, for all current and future code)

R1. **Coordination lives in the database only.** Allowed: `SELECT … FOR UPDATE` (JPA `PESSIMISTIC_WRITE`) for an existing row; `pg_advisory_xact_lock` for a row that does not exist yet (uniqueness, first insert) with a fixed lock order; `FOR UPDATE SKIP LOCKED` for claiming work rows; unique indexes plus `INSERT … ON CONFLICT`; conditional `UPDATE … WHERE` (compare and set). Not allowed in service code: `synchronized` for business coordination, `java.util.concurrent.locks`, in-memory maps/queues as shared state, `@Version`, session-level advisory locks (`pg_advisory_lock`), a `@Scheduled` job that has no lease.
R2. **No network call inside a database transaction.** The only network peer inside a transaction is PostgreSQL. This covers HTTP (RestClient/WebClient), Kafka (`KafkaTemplate`), and anything else remote. Pattern: do remote calls first, outside; then open a short transaction. Work that must follow a commit is a **callback** that starts its own mini transaction.
R3. **Every retry is bounded and spread out**: attempt counter, exponential backoff with jitter, a maximum, then a terminal state that a human can see.
R4. Each mini transaction does one thing (claim / apply result / cancel one row), takes locks in the documented order, and is short.

## Outbox: schema (frozen)

New Flyway migration in every service that has an `outbox_event` table (never edit an applied migration). Version numbers are fixed so two agents cannot collide:

| service | outbox migration | job-lease migration |
|---|---|---|
| auth | V4__outbox_relay_state.sql | none |
| player | V2__outbox_relay_state.sql | none |
| wallet | V3__outbox_relay_state.sql | none |
| world | V4__outbox_relay_state.sql | none |
| home-view | V6__outbox_relay_state.sql | none |
| network | V5__outbox_relay_state.sql | V6__create_job_lease.sql |
| fleet | V3__outbox_relay_state.sql | V4__create_job_lease.sql |

Content of every `*_outbox_relay_state.sql` (identical):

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

`attempts`, `last_error`, `published_at` stay as they are. The test schema `../../libs/outbox/src/test/resources/outbox-schema.sql` gets the same columns and indexes.

States: `PENDING` (waiting or in flight) → `PUBLISHED` (acknowledged by Kafka) or → `DEAD` (gave up after `maxAttempts`). `DEAD` rows are kept (not cleaned up with published rows), `last_error` says why, and a manual re-queue is one SQL statement documented in the ADR: `UPDATE outbox_event SET status='PENDING', attempts=0, next_attempt_at=now(), dead_at=NULL WHERE id=…`.

## Outbox: relay algorithm (frozen)

Config `outbox.relay.*` (defaults in `OutboxProperties`, nothing needs to change in any service's `application.yml`):

| property | default | meaning |
|---|---|---|
| `poll-interval` | 500ms | base wait between ticks; each tick sleeps `poll-interval × random(1.0 … 1.5)` so replicas drift apart |
| `batch-size` | 100 | rows claimed per tick |
| `send-timeout` | 10s | per send; applied with `orTimeout` on the future |
| `lease-duration` | 30s | must be larger than `send-timeout` (validated at startup) |
| `max-attempts` | 10 | the claim that makes `attempts` reach this value is the last |
| `backoff-initial` | 2s | |
| `backoff-multiplier` | 2.0 | |
| `backoff-max` | 5m | |
| `callback-threads` | 4 | bounded executor for callbacks |
| `retention` / `cleanup-interval` | 7d / 1h | for `PUBLISHED` rows only |

Backoff after failed attempt `n` (1-based): `d = min(backoff-max, backoff-initial × multiplier^(n-1))`, then **equal jitter**: wait = `d/2 + random(0 … d/2)`. Inject the `Clock` and a `RandomGenerator` so tests are deterministic.

One tick:

1. **Reap (mini transaction A, native SQL)**: `UPDATE … SET status='DEAD', dead_at=:now, last_error=coalesce(last_error,'lease expired after max attempts') WHERE status='PENDING' AND locked_until < :now AND attempts >= :maxAttempts`. Rows whose replica crashed mid-send and that already used all attempts become `DEAD` here.
2. **Claim (mini transaction B, native SQL, one statement)**: pick due rows with `FOR UPDATE SKIP LOCKED` and mark them in the same statement:
   - due = `status='PENDING' AND next_attempt_at <= :now AND (locked_until IS NULL OR locked_until < :now) AND attempts < :maxAttempts`
   - per-aggregate order: skip a row if an earlier `PENDING` row of the same `(aggregate_type, aggregate_id)` exists (`NOT EXISTS … (occurred_at, id) < (o.occurred_at, o.id)`). An earlier row that is waiting for its backoff therefore holds back its successors; a `DEAD` row does not (it is no longer `PENDING`).
   - `ORDER BY occurred_at, id LIMIT :batch`
   - set `locked_until = :now + lease-duration`, `lock_token = :token` (a fresh UUID per tick), `attempts = attempts + 1`; `RETURNING` the columns needed to build the record.
   Commit. Now no transaction and no lock is open.
3. **Send (no transaction)**: for each claimed row build the `ProducerRecord` (same key, topic and headers as today) and call `kafkaTemplate.send(record)` **without** `.get()`. Attach the callback with `whenCompleteAsync(callback, callbackExecutor)` so the Kafka producer I/O thread never runs database code. Bound the in-flight sends to `batch-size` (the claim size already does this).
4. **Callback, success (mini transaction C)**: `UPDATE outbox_event SET status='PUBLISHED', published_at=:now, locked_until=NULL, lock_token=NULL, last_error=NULL WHERE id=:id AND lock_token=:token AND status='PENDING'`.
5. **Callback, failure (mini transaction D)**: if `attempts >= max-attempts` → `status='DEAD', dead_at=:now`; else `next_attempt_at = :now + backoff(attempts)`. Both set `last_error` (truncated to 2000 chars) and clear `locked_until`/`lock_token`. Same `WHERE id=:id AND lock_token=:token AND status='PENDING'`.
6. If a callback updates 0 rows, the lease expired and another replica took the row (fencing by `lock_token`): log at WARN and do nothing. Kafka may then have received the event twice; that is covered by at-least-once delivery and the consumer inbox (`processed_event`), unchanged.
7. Cleanup (own mini transaction, per batch): `DELETE FROM outbox_event WHERE id IN (SELECT id FROM outbox_event WHERE status='PUBLISHED' AND published_at < :cutoff ORDER BY published_at LIMIT :n FOR UPDATE SKIP LOCKED)`; repeat while a full batch was deleted.
8. Drain: after a callback marks a row published, ask the scheduler to run the next tick right away (so successors of the same aggregate are not delayed by `poll-interval`). Use a simple in-memory "wake" flag on the local scheduler thread. This is a local latency optimisation only; correctness never depends on it.

The per-service advisory lock `outbox-relay:<producer>` is **removed**: any number of replicas relay concurrently and safely. `OutboxRelayScheduler` keeps its `SmartLifecycle` and single-threaded executor; its `synchronized` lifecycle methods are local thread management, not coordination, and are the one allowed exception to R1 (listed in the ArchUnit rule).

Producer settings: `acks=all`, `enable.idempotence=true`, bounded `delivery.timeout.ms` below `lease-duration`. Apply them in the outbox auto-configuration only if the service does not set them.

Metrics through Micrometer when a `MeterRegistry` bean exists (actuator is on the classpath): `outbox.claimed`, `outbox.published`, `outbox.failed`, `outbox.dead` counters tagged `producer`, and a gauge `outbox.pending.oldest.age.seconds`. WARN log on each `DEAD` transition including event id, type, attempts and error.

## Job coordination (frozen)

Scheduled jobs are the other source of repeated work. Each service that has jobs gets a table (migrations above) and a tiny library:

```sql
CREATE TABLE job_lease (
    name         VARCHAR(100) PRIMARY KEY,
    locked_until TIMESTAMPTZ  NOT NULL,
    locked_by    VARCHAR(100) NOT NULL
);
```

New module `libs/job-lease` (package `com.airlinemanager.joblease`, wired by an auto-configuration, depends on Spring TX and JPA like `../../libs/outbox`; Agent 2 adds it to `../../settings.gradle.kts` and to the build files of network and fleet only):

- `JobLeases.tryAcquire(name, duration)`: its own mini transaction, one native statement: `INSERT INTO job_lease (name, locked_until, locked_by) VALUES (:n, :until, :me) ON CONFLICT (name) DO UPDATE SET locked_until=:until, locked_by=:me WHERE job_lease.locked_until < :now RETURNING 1`. Returns true when this replica got the lease. `:me` is a per-process UUID.
- `JobLeases.release(name)`: mini transaction `UPDATE job_lease SET locked_until=:now WHERE name=:n AND locked_by=:me`.
- A job is: `if (!leases.tryAcquire(name, leaseDuration)) return;` then do the work in **per-row mini transactions that claim with `FOR UPDATE SKIP LOCKED`**, then `release`. The lease only prevents all replicas scanning at once; row-level `SKIP LOCKED` is what guarantees correctness if the lease ever expires mid-run. Lease duration = 2 × the job interval, not longer than 5 minutes.
- Jobs: `network.payment-timeout`, `fleet.payment-timeout`, `fleet.worn-out`. Job intervals get jitter (`fixedDelay` plus a random initial delay).
- Payment-timeout services: replace "list ids without locks, then lock each" with `findOverdueForUpdateSkipLocked(cutoff, limit)` (native `FOR UPDATE SKIP LOCKED`) inside the cancelling transaction, one transaction per batch of at most 25 rows, so replicas take disjoint rows. The domain check `cancelIfPaymentOverdue` stays as the second check.
- `WornOutService`: the per-aircraft transaction locks with `FOR UPDATE SKIP LOCKED` (skipped = another replica has it).

## Database settings (frozen)

Every service connection gets `lock_timeout=5s`, `statement_timeout=30s`, `idle_in_transaction_session_timeout=30s` (a transaction that waits on a remote call by mistake is killed instead of holding locks). Set once per service in `application.yml` through `spring.datasource.hikari.connection-init-sql` (or the JDBC `options` parameter if that is how the URL is built). Tests may override. A lock timeout surfaces as a clean 409/503 for requests and as a retry for Kafka listeners (it is a transient exception for the existing error handler).

## No remote call in a transaction: enforcement (frozen)

1. Marker annotation `@RemoteCall` in `../../libs/domain-core` (`com.airlinemanager.domaincore.RemoteCall`, `@Retention(RUNTIME)`, on a type or method) for every outbound port that leaves the process. Applied to `AirportCatalogue` (network) and `RunwayCategories` (fleet).
2. ArchUnit rule in each service's existing architecture test (new test class `NoRemoteCallInTransactionRulesTest`): classes in `..application.service..` that have a `@Transactional` method must not depend on a `@RemoteCall` type or on `KafkaTemplate`, `RestClient`, `WebClient`, `RestTemplate`. Adapters annotated `@Component` that wrap `RestClient`/`WebClient` must not carry `@Transactional`.
3. Runtime guard: each remote adapter calls a small static `requireNoTransaction()` first (`TransactionSynchronizationManager.isActualTransactionActive()` → `IllegalStateException("Remote call inside a database transaction")`), plus a unit test per adapter. This catches calls that ArchUnit cannot see (a non-transactional bean called from a transactional one). Listener beans are checked too: `@KafkaListener` handlers call the application service, which is the transaction boundary; the handler itself must not call remote services.
4. ArchUnit rule: main code must not use `java.util.concurrent.locks..`, `javax/jakarta.persistence.Version`, or `pg_advisory_lock(` / `pg_try_advisory_lock(` in SQL strings (session-level locks); the only `synchronized` allowed is `OutboxRelayScheduler`.

## Lock inventory (Agent 2 writes it into ADR 0019)

For every lock site in the repository: the file, what it protects, the mechanism, and why it is the right one. Required classification: existing row → row lock; first insert/unique across rows → advisory xact lock (or a unique index with `ON CONFLICT`, preferred when it is enough); queue/claim → `SKIP LOCKED`. Read-modify-write without a lock is a bug: the agent must find every one (start from every `application/service` class that calls `save(` and check it loaded with a lock or in a conditional update) and fix it in this round. Known unlocked reads that are fine (pure reads or pre-checks that the locked path repeats): `GetFleetService`, `GetRoutesService`, `GetHubsService`, `QuoteRouteService`, `AssignAircraftService` first check, `LogInService`.

## ADRs

- ADR 0018 (Agent 1): transactional outbox relay with mini transactions, retry and dead state. Supersedes the relay paragraph of ADR 0007/outbox docs where it conflicts.
- ADR 0019 (Agent 2): database-level coordination, job leases, no remote call in a transaction, lock inventory. **Also edits ADR 0001**: strike the "relay's Kafka send is the one deliberate exception" sentence and link to 0018/0019 (status line: amended).
- ADR 0017 stays reserved for the operations context.
- `../../ARCHITECTURE.md`: Agent 1 edits section 7 (events/outbox) only; Agent 2 edits section 5 (locking) and section 13 (conventions) only; Agent 3 edits section 6 (frontend) only.

## Frontend (Agent 3)

All server state through TanStack React Query (`QueryClientProvider` once in `main.tsx`, `useQuery`/`useMutation`, invalidation after mutations, polling with `refetchInterval` and a stop condition), every API response parsed with a `zod` schema at the HTTP boundary (types via `z.infer`). The profile, network, fleet and hubs slices are migrated so no feature keeps its own fetch/poll hook. No visual change, no new screens, no new endpoints.
