# DONE: Agent 2 (db coordination), round 5

Branch `feature/db-coordination`. Contract: `docs/next/multi-instance-hardening-brief.md`.
Decisions: `docs/decisions/agent-dbcoord.md`. ADR: `docs/adr/0019-database-coordination-and-job-leases.md`.

## Built

1. **Lock inventory and read-modify-write audit** (decision log D1/D2, ADR 0019 table). Every
   `application/service` class that saves was checked. One gap fixed: fleet `ReplicateRoutesService`
   inserted the first replica row without a lock; it now takes an advisory xact lock
   (`RouteReplica.lockForReplication`) before the row lock.
2. **`libs/job-lease`**: `JobLeases.tryAcquire/release` exactly as in the brief (native
   `INSERT … ON CONFLICT DO UPDATE … WHERE locked_until < :now RETURNING 1`, `REQUIRES_NEW` mini
   transaction each, per-process `locked_by`), `JobSchedules` (lease `min(2 × interval, 5 min)`,
   jittered initial delay), `JobLeaseAutoConfiguration`. Added to `settings.gradle.kts`, the root
   `build.gradle.kts` library list (needed for toolchain and BOM) and the network and fleet builds.
   Migrations network `V6__create_job_lease.sql`, fleet `V4__create_job_lease.sql`.
3. **Jobs**: network `PaymentTimeoutJob` (`network.payment-timeout`), fleet `PaymentTimeoutJob`
   (`fleet.payment-timeout`) and `WornOutAircraftJob` (`fleet.worn-out`) take the lease, work in
   mini transactions claiming with `FOR UPDATE SKIP LOCKED` (payment timeouts:
   `findOverdueForUpdateSkipLocked(cutoff, 25)` inside `cancelOverdueBatch` / `expireOverdueBatch`;
   worn-out: `findByIdForUpdateSkipLocked` per aircraft), keep the domain re-check, release in
   `finally`. `SchedulingConfig` registers them as fixed-delay tasks with a jittered initial delay.
   Existing single-row use cases (`cancelIfOverdue`, `expireIfOverdue`, `overduePayments`) kept.
4. **Remote calls**: `@RemoteCall` in `libs/domain-core`, on `AirportCatalogue` and
   `RunwayCategories`. `WorldAirportCatalogue` and `WorldRunwayCategories` call
   `requireNoTransaction()` first (unit test each). The new ArchUnit rule found `GetHubsService`
   mixing read-only transactions with the remote quote: transactions removed. No other outbound
   adapter exists (gateway is a proxy without a database).
5. **ArchUnit**: `NoRemoteCallInTransactionRulesTest` and `CoordinationSourceRulesTest` in all seven
   services with a database (enforcement items 2 and 4). Verified they fail on a planted violation.
6. **Database settings**: `lock_timeout=5s`, `statement_timeout=30s`,
   `idle_in_transaction_session_timeout=30s` via `spring.datasource.hikari.connection-init-sql` in
   all seven `application.yml`. Persistence adapters became `@Repository` (exception translation);
   `PessimisticLockingFailureException` / `QueryTimeoutException` → 503 `system.busy` +
   `Retry-After: 1` in every `ApiExceptionHandler` (unit test each).
7. **Kafka consumers**: all five consuming services already had 5 attempts with exponential backoff
   then the DLT; kept. `KafkaConsumerConfigTest` per service proves lock/statement timeouts are
   retried and poison records are not. DLT runbook in ADR 0019.
8. **Docs**: ADR 0019 (accepted); ADR 0001 amended (exception sentence struck, status "amended by
   0018 and 0019"); ARCHITECTURE.md sections 5 and 13.

Fast checks run and green: `./gradlew build` (all modules: compile, unit, web-slice, ArchUnit,
source-scan tests), which includes `:libs:job-lease:build` and every changed service's
`compileJava` and `test`.

## Needs CI (Docker / Testcontainers, not run here)

- `libs/job-lease` `JobLeasesIntegrationTest`: two and eight competing instances, expiry, release,
  auto-configuration.
- network `CoordinationIntegrationTest`: SKIP LOCKED claim skips a held route without waiting,
  four concurrent runs cancel each route exactly once, the lease admits one holder, the connection
  carries the timeouts.
- fleet `FleetServiceIntegrationTest` (new tests): SKIP LOCKED timeout claim, concurrent timeout
  runs expire each request once, concurrent open/close of an unseen route never collides on the
  first insert, connection timeouts.
- All existing integration tests now run with the timeouts and the leased jobs (they call
  `timeoutJob.run()` by hand; leases use the system clock so the moved test clock does not interfere).

## Contract deviations

- None in behaviour. Notes:
  - The brief's jobs use "`fixedDelay` plus a random initial delay"; this is done with
    `SchedulingConfigurer` / `FixedDelayTask` instead of `@Scheduled` (which cannot take a random
    initial delay). Same effect.
  - `JobLeases` takes `:now` from the system clock rather than the service's `Clock` bean (reason in
    the decision log D4).
  - Root `build.gradle.kts` was edited (one list entry and the BOM block now covers job-lease too);
    the brief only named `settings.gradle.kts` and the two service builds, but the module does not
    build otherwise.
  - The ADR 0018 file name is assumed (`0018-transactional-outbox-relay.md`); check the link at merge.
  - Fleet and network migrations leave V3 / V5 for Agent 1; merge both before deploying.
