# Decision log: Agent 1 (outbox relay hardening, branch `feature/outbox-relay`)

The project owner pre-approved every option marked "(Recommended)". The binding contract is
`docs/next/multi-instance-hardening-brief.md` (round 5, frozen). The resulting design is
[ADR 0018](../adr/0018-outbox-relay-mini-transactions.md).

## Plan

1. Seven identical migrations `*__outbox_relay_state.sql` (auth V4, player V2, wallet V3,
   world V4, home-view V6, network V5, fleet V3) with the brief's SQL; same shape in the test
   schema `libs/outbox/src/test/resources/outbox-schema.sql`.
2. `OutboxEventEntity` maps the new columns read-only; `markPublished`/`markFailed` removed
   (all relay state changes are native SQL now).
3. `OutboxStore` (package-private interface) + `JpaOutboxStore` (package-private, all native SQL,
   each method one `REQUIRES_NEW` `TransactionTemplate` mini transaction).
4. `OutboxBackoff` (exponential, capped, equal jitter), `OutboxProperties` new `relay.*` keys and
   `validate()`.
5. `OutboxRelay`: reap, claim, send without a transaction, callbacks on a bounded executor, fencing
   by `lock_token`, in-flight bound, wake hook, `awaitIdle`.
6. `OutboxRelayScheduler`: no advisory lock, jittered sleep, wake flag, batched cleanup, stop waits
   for in-flight callbacks.
7. `OutboxMetrics` (no-op / Micrometer), producer defaults through a
   `DefaultKafkaProducerFactoryCustomizer`.
8. Unit tests (relay, backoff, properties, producer defaults) and the Testcontainers integration
   test (CI only). ADR 0018, ARCHITECTURE.md section 7, DONE file.

## Decisions

| # | Question | Options | Chosen | Why |
|---|---|---|---|---|
| 1 | How can `OutboxRelayTest` use a "fake store" if the SQL lives in one class? | (a) **Package-private interface `OutboxStore`, package-private `JpaOutboxStore` holds every native statement (Recommended)**; (b) one concrete class, faked by subclassing | (a) | The brief says "one package-private class (for example OutboxStore)": all SQL is still in one class; the interface only lets the unit test swap it. Subclassing a class that needs an `EntityManager` is brittle. |
| 2 | How are `status`, `next_attempt_at`, `locked_until`, `lock_token`, `dead_at` written on insert? | (a) **Mapped `insertable = false, updatable = false`, so the database defaults (`'PENDING'`, `now()`) apply; every change goes through `JpaOutboxStore` (Recommended)**; (b) set them in the entity constructor | (a) | One writer of relay state (the store). The writer has no clock, and `now()` is exactly what the migration defines for existing rows. |
| 3 | `status` as a Java enum column? | (a) **`String` column, `OutboxStatus getStatus()` converts (Recommended)**; (b) `@Enumerated(STRING)` | (a) | Zero risk with `ddl-auto=validate` across Hibernate versions; the database check constraint guards the values. |
| 4 | `markPublished` / `markFailed` on the entity | (a) **Remove (Recommended)**; (b) keep | (a) | No longer used: all transitions are fenced native updates. Only the old relay and the old integration test called them (both rewritten). |
| 5 | Payload in the `RETURNING` list | (a) **`CAST(payload AS text)` (Recommended)**; (b) `payload::text` | (a) | Hibernate's native-query parser can mistake `::` for a parameter prefix. |
| 6 | Order of claimed rows | (a) **Sort the `RETURNING` rows in Java by `(occurred_at, id)` (Recommended)** | (a) | `UPDATE … RETURNING` does not guarantee order. Only one row per aggregate can be claimed anyway (the `NOT EXISTS` rule), so this only affects send order across aggregates. |
| 7 | Bounding in-flight sends when a wake starts the next tick before the previous batch is acknowledged | (a) **Count in-flight rows; a tick claims at most `batch-size − inFlight` (Recommended)**; (b) rely on the claim size only | (a) | With wake-ups a second tick can start while the first batch is still in flight; (b) would allow more than `batch-size` sends at once, which the brief forbids. |
| 8 | `KafkaTemplate.send` can block (metadata wait, `max.block.ms`) before it returns a future; a slow batch could outlive its lease | (a) **Before each send check `now + send-timeout <= locked_until`; rows past that deadline are not sent and go through the failure callback ("lease deadline reached before send") (Recommended)**; (b) send anyway | (a) | Never sends a row whose lease may already belong to another replica. Costs one attempt, which backoff and `max-attempts` bound. |
| 9 | Synchronous exception from `send(...)` or a bad payload | (a) **Treated as a failed attempt through the same callback path (Recommended)** | (a) | One code path; a poison row ends `DEAD` instead of blocking its aggregate forever. |
| 10 | Callback executor | (a) **Fixed pool of `callback-threads` daemon threads (`outbox-callback-N`), unbounded queue, owned and closed by the relay (Recommended)**; (b) an `Executor` bean | (a) | The queue never holds more than `batch-size` tasks because in-flight rows are bounded (#7). An `Executor` bean would switch off Spring Boot's `applicationTaskExecutor` (`@ConditionalOnMissingBean(Executor)`). A rejected callback (only after shutdown) is logged and the row's lease expires normally. |
| 11 | Failure callback: how does it know the attempt number? | (a) **From the claimed row (`attempts` after the claim's `+1`); the fenced update guarantees the row was not re-claimed meanwhile (Recommended)**; (b) re-read the row | (a) | No extra query; if the token no longer matches the update changes 0 rows anyway. |
| 12 | `outbox.failed` counter | (a) **Incremented on every failed attempt, including the one that ends `DEAD`; `outbox.dead` also on reap (Recommended)** | (a) | `failed` = failed sends, `dead` = rows given up; both readable on their own. |
| 13 | `outbox.pending.oldest.age.seconds` gauge | (a) **Computed when scraped, one read-only mini transaction (`min(occurred_at)` of `PENDING` rows), `NaN` if the database is unavailable (Recommended)**; (b) refreshed every tick | (a) | (b) adds a query every 500 ms per replica for a value scraped every 15–60 s. |
| 14 | Metrics wiring without a hard Micrometer dependency | (a) **`OutboxMetrics` interface; Micrometer implementation created in a nested configuration `@ConditionalOnClass(MeterRegistry)` only when a unique `MeterRegistry` bean exists, no-op otherwise; `micrometer-core` is `compileOnly` (Recommended)** | (a) | The brief: "only if a MeterRegistry bean exists". All services have actuator. |
| 15 | Backoff multiplier validation ("backoff values positive") | (a) **`backoff-initial > 0`, `backoff-max >= backoff-initial`, `backoff-multiplier >= 1.0` (Recommended)**; (b) multiplier only `> 0` | (a) | A multiplier below 1 makes retries come faster, which breaks R3's "spread out"; nobody configures it today. Also validated: `batch-size >= 1`, `callback-threads >= 1`, `poll-interval > 0`, `send-timeout > 0`. |
| 16 | Where is `OutboxProperties.validate()` called? | (a) **When the relay bean is created (fails startup) (Recommended)** | (a) | The relay is the only user of `relay.*`; no extra validation dependency needed. |
| 17 | Wake mechanism ("simple in-memory wake flag") | (a) **`ArrayBlockingQueue<Boolean>(1)`: `offer` sets the flag, the loop waits with `poll(sleep)` (Recommended)**; (b) `wait`/`notify`; (c) `java.util.concurrent.locks.Condition` | (a) | A one-slot queue is a flag the sleeping thread can wait on. (c) is banned by R1's ArchUnit rule; (b) would share the monitor of the `synchronized` lifecycle methods. |
| 18 | Scheduler loop shape | (a) **One loop on the single `outbox-relay` thread: tick, maybe one cleanup batch, sleep `poll-interval × [1.0, 1.5)` or until woken (Recommended)**; (b) `scheduleWithFixedDelay` | (a) | The sleep differs every tick (jitter) and must be interruptible by the wake flag. |
| 19 | Drain after a full batch (old relay looped immediately) | (a) **No immediate loop; every published row wakes the next tick (Recommended)** | (a) | Right after a full claim all capacity is in flight (#7), so an immediate tick would claim nothing. |
| 20 | Cleanup batch size and pacing | (a) **`batch-size` rows per delete; while a batch was full, one more batch runs after each tick until a short batch (Recommended)**; (b) loop all batches at once | (a) | The brief fixes no `:n`; reusing `batch-size` adds no config key. Interleaving keeps a large backlog from delaying the relay. |
| 21 | Stop | (a) **Stop the loop, wait for the thread (`send-timeout + 1 s`), then wait up to `send-timeout + 1 s` for in-flight callbacks; callback pool closed when the relay bean is destroyed (Recommended)** | (a) | "Stop must wait briefly for in-flight callbacks"; anything left is fenced by its lease. |
| 22 | Producer defaults | (a) **`DefaultKafkaProducerFactoryCustomizer` that sets only absent keys: `acks=all`, `enable.idempotence=true`, `request.timeout.ms=min(30 s, send-timeout)`, `max.block.ms=send-timeout`, `delivery.timeout.ms=lease-duration − 1 s` (only if it is still `>= linger.ms + request.timeout.ms`, Kafka's own rule) (Recommended)** | (a) | Brief: "apply only if the service does not set them". `max.block.ms` is added so `send` cannot block 60 s (default) on a missing broker (#8). |
| 23 | Services already set `delivery.timeout.ms: 30000`, equal to the default lease (30 s), not below it | (a) **Leave their `application.yml` alone (not my files); flag for Agent 4 (Recommended)** | (a) | Correctness does not depend on it: `orTimeout(send-timeout)` runs the callback after 10 s, and a late broker write is a duplicate covered by the inbox. Suggest 25000 in a later change. |
| 24 | `AdvisoryLocks` | (a) **Keep it (services use `lockForTransaction`), update its Javadoc: no longer elects a relay (Recommended)**; (b) delete `tryLockForTransaction` | (a) | Not mine to remove public API that other code may use; the relay simply stops calling it. |
| 25 | `OutboxRelay` constructor visibility | (a) **Package-private (takes the package-private store); created by the auto-configuration (Recommended)** | (a) | Services never constructed it; tests live in the same package. |
| 26 | "Send path runs with no active transaction" guard | (a) **`relayOnce()` throws `IllegalStateException` if a transaction is active; unit test proves it, and the fake `KafkaTemplate` asserts no transaction and no open store call on every send (Recommended)** | (a) | Fails loudly if someone ever wraps the relay in `@Transactional`. |
| 27 | Integration-test clock | (a) **A mutable test `Clock` passed to the relay; rows are due because the clock starts 1 s after the database `now()` (Recommended)** | (a) | Backoff, lease expiry and reap become deterministic without sleeping. |
| 28 | Old tests `onlyOneReplicaRelaysAtATime` and `advisoryLockKeyIsStable…`, and `OutboxRelay.advisoryLockKey` | (a) **Remove them: the brief removes the relay's advisory lock (Recommended)** | (a) | They tested the behaviour the brief withdraws; the advisory-lock blocking test (still used by services) stays. |
| 29 | Integration-test topics | (a) **A random topic per test (Recommended)**; (b) one shared topic | (a) | With several publishing tests, "consume from earliest" on a shared topic would mix their records. |
| 30 | What a `DEAD` row means for its aggregate's later events | (a) **They flow (the brief: "a DEAD row does not hold back"); ADR 0018 and section 7 say consumers may then see a gap, and warn that re-queueing re-orders (Recommended)** | (a) | Frozen contract; documented so operators know the consequence. |
| 31 | ADR file name | (a) **`0018-outbox-relay-mini-transactions.md` (Recommended)** | (a) | Matches the numbering reserved in the brief and the existing naming style. |
| 32 | Gauge `outbox.pending.oldest.age.seconds` vs the old doc's `outbox_unpublished_rows` in ARCHITECTURE.md section 11 | (a) **Leave section 11 alone (not mine); flag for Agent 4 (Recommended)** | (a) | Only section 7 is mine to edit. |
