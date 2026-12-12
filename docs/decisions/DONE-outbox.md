# DONE: Agent 1, outbox relay hardening (round 5)

Branch `feature/outbox-relay`, not pushed. Contract: `docs/next/multi-instance-hardening-brief.md`
(sections "Outbox: schema" and "Outbox: relay algorithm"). Design: [ADR 0018](../adr/0018-outbox-relay-mini-transactions.md).
Decisions: [agent-outbox.md](agent-outbox.md).

## What was built

- **Migrations** (identical SQL, exactly the brief's): auth `V4`, player `V2`, wallet `V3`, world `V4`,
  home-view `V6`, network `V5`, fleet `V3`, all `__outbox_relay_state.sql`. No applied migration
  was edited. Test schema `libs/outbox/src/test/resources/outbox-schema.sql` has the same columns,
  constraint and indexes.
- **`libs/outbox`**
  - `OutboxStatus` (`PENDING`, `PUBLISHED`, `DEAD`); `OutboxEventEntity` maps the new columns
    read-only (inserts use the database defaults); `markPublished` / `markFailed` removed.
  - `OutboxStore` (package-private port) and `JpaOutboxStore` (package-private): reap, claim,
    published, reschedule, dead, cleanup batch, oldest pending; native SQL, each method its own
    `REQUIRES_NEW` mini transaction through a `TransactionTemplate`; every callback update fenced by
    `lock_token` and `status = 'PENDING'`.
  - `OutboxRelay`: reap → claim → send without a transaction (refuses to run inside one), no
    `get()`, `orTimeout(send-timeout)`, `whenCompleteAsync(callback, callbackExecutor)` on a fixed
    pool of `callback-threads`; success/failure callbacks per the brief; lost lease = WARN, no-op;
    in-flight sends bounded by `batch-size`; rows whose lease could end mid-send are not sent;
    injected `Clock` and `RandomGenerator`.
  - `OutboxBackoff`: `min(max, initial × multiplier^(n−1))` with equal jitter `[d/2, d]`.
  - `OutboxRelayScheduler`: no advisory lock; `SmartLifecycle`, one thread; sleep
    `poll-interval × random(1.0 … 1.5)`; wake flag after a publish; cleanup in `SKIP LOCKED` batches
    interleaved with ticks; stop waits for in-flight callbacks.
  - `OutboxProperties`: new `lease-duration`, `max-attempts`, `backoff-initial`,
    `backoff-multiplier`, `backoff-max`, `callback-threads` with the brief's defaults; existing names
    unchanged; `validate()` fails startup (lease > send-timeout, max-attempts ≥ 1, positive backoff …).
  - Metrics: `outbox.claimed`, `outbox.published`, `outbox.failed`, `outbox.dead`,
    `outbox.pending.oldest.age.seconds`, tagged `producer`, only when a `MeterRegistry` bean exists
    (`micrometer-core` is `compileOnly`). WARN log on every `DEAD` transition (id, type, attempts, error).
  - `OutboxProducerDefaults`: `acks=all`, `enable.idempotence=true`, bounded `request.timeout.ms`,
    `max.block.ms`, `delivery.timeout.ms` below the lease, each only if the service did not set it.
  - `AdvisoryLocks` kept (services use it); Javadoc no longer mentions relay election.
- **Tests**
  - Unit (run in `build`): `OutboxRelayTest` (success, backoff with fixed clock and random,
    max-attempts → DEAD, late callback with a wrong token, callback thread ≠ completing thread,
    sends with no transaction and outside every store call, refusal inside a transaction,
    per-aggregate in-flight rule, in-flight bound, send timeout, synchronous send failure and bad
    payload, lease deadline, reap metrics, batched cleanup, error truncation),
    `OutboxBackoffTest` (monotonic, capped, no overflow, jitter in `[d/2, d]`),
    `OutboxPropertiesTest`, `OutboxProducerDefaultsTest`, `MicrometerOutboxMetricsTest`,
    `OutboxRelaySchedulerTest` (jittered sleep, wake, stop waits for callbacks, failing tick).
  - Integration (`@Tag("integration")`, Testcontainers Postgres + Kafka): rewritten
    `OutboxIntegrationTest`: two relays publish 100 rows of 10 aggregates, nothing lost, order per
    aggregate kept; a failing row retried with growing delay, `DEAD` after `max-attempts`, other
    aggregate unaffected, successor released by the `DEAD`; expired lease taken over by another
    replica and the late callback fenced; reap marks exhausted leased rows `DEAD`; claim skips rows
    locked by another transaction; cleanup removes only old `PUBLISHED` rows in batches and keeps
    `DEAD`; producer defaults applied; relay refuses to run in a transaction; envelope, key,
    headers; writer, inbox and advisory-lock tests kept.
- **Docs**: ADR 0018 (accepted), ARCHITECTURE.md section 7 (table shape, relay algorithm, ordering,
  re-queue SQL, producer config). Nothing outside section 7 was edited.

## Checks run locally

- `./gradlew :libs:outbox:build`: passes (36 unit tests; run three times, no flakes).
- `./gradlew :services:<svc>:compileJava :services:<svc>:test` for auth, player, wallet, world,
  home-view, network and fleet: all pass.

## Not verified locally (needs Docker; CI runs `./gradlew integrationTest`)

- `OutboxIntegrationTest` and every service's Testcontainers test, so in particular:
  the seven migrations on a real PostgreSQL (incl. `DROP INDEX ix_outbox_unpublished` and the
  backfill), `ddl-auto=validate` of the entity against them, the native statements
  (`UPDATE … RETURNING` read through `getResultList`, row-value comparison, `SKIP LOCKED`
  subqueries), the Java type Hibernate returns for a native `timestamptz` (handled for `Instant`,
  `OffsetDateTime`, `ZonedDateTime`, `Timestamp`), and the producer settings against a real broker.

## Contract deviations and notes for Agent 4

- **None in schema, algorithm, config names, states or migration file names.**
- Additions beyond the brief, all recorded in the decision log: the "not sent past
  `locked_until − send-timeout`" rule (#8), the in-flight bound for wake-up ticks (#7),
  `max.block.ms` and `request.timeout.ms` defaults (#22), cleanup batch size = `batch-size` (#20,
  the brief fixes no value), `backoff-multiplier >= 1.0` validation (#15).
- Every service `application.yml` sets `delivery.timeout.ms: 30000`, equal to (not below) the
  default 30 s lease. Not changed (not my files); correctness does not depend on it (#23).
  Suggest 25000.
- ARCHITECTURE.md section 11 still names a metric `outbox_unpublished_rows`; the gauge is now
  `outbox.pending.oldest.age.seconds` (#32). Section 11 is not mine.
- For Agent 2's ArchUnit rule: `OutboxRelayScheduler` is the only class with `synchronized`; its wake
  flag is a one-slot `ArrayBlockingQueue` (local thread management, #17). No
  `java.util.concurrent.locks`, no session-level advisory lock anywhere in `libs/outbox`.
