# Agent 2 (db coordination) decision log, round 5

Contract: `docs/next/multi-instance-hardening-brief.md` (frozen). Standing rule: no questions to the
user; every open point is decided here, taking the recommended option.

## D1. Lock inventory (input for ADR 0019)

Every lock site in main code, found with
`grep -rnE "PESSIMISTIC_WRITE|PESSIMISTIC_READ|pg_advisory|lockFor|lockPair|lockRegistrations|SKIP LOCKED|synchronized"`.
Classification as in the brief: existing row → row lock; first insert / unique across rows →
advisory xact lock (or unique index + `ON CONFLICT`); queue/claim → `SKIP LOCKED`.

| # | service | file (lock site) | protects | mechanism | why this one |
|---|---|---|---|---|---|
| 1 | auth | `UserAccountPersistenceAdapter.lockForRegistration` | username and email uniqueness on registration | `pg_advisory_xact_lock` on `identity.username:<u>`, then `identity.email:<e>` (fixed order); unique indexes as backstop | first insert, no row to lock |
| 2 | player | `PlayerPersistenceAdapter.lockForCreation` | one player per user account (`UserRegistered` redelivered or duplicated) | advisory xact lock `player.create:<id>`; PK backstop | first insert |
| 3 | player | `PlayerSpringDataRepository.findByIdForUpdate` | profile update | `PESSIMISTIC_WRITE` | existing row |
| 4 | wallet | `WalletPersistenceAdapter.lockForOpening` | one wallet per player | advisory xact lock `wallet.open:<player>`; PK backstop | first insert |
| 5 | wallet | `WalletSpringDataRepository.findByIdForUpdate` | balance under concurrent debit/credit, request-log replay | `PESSIMISTIC_WRITE` (taken before the request-log lookup) | existing row |
| 6 | world | `GameWorldPersistenceAdapter.lockForStart` | the single game world is started once | advisory xact lock `world.start:<id>` | first insert |
| 7 | home-view | `HomeDashboardPersistenceAdapter.lockForProjection` | dashboard projection per player (row may not exist yet) | advisory xact lock per player | projection row may be absent; one key covers both cases |
| 8 | home-view | `HomeRoutePersistenceAdapter.lockForProjection` | route projection | advisory xact lock per route | as 7 |
| 9 | home-view | `HomeHubPersistenceAdapter.lockForProjection` | hub projection | advisory xact lock per hub | as 7 |
| 10 | home-view | `HomeFleetPersistenceAdapter.lockForProjection` | fleet counters per player | advisory xact lock per player | as 7 |
| 11 | home-view | `GameClockPersistenceAdapter.lockForProjection` | single game clock row | advisory xact lock `<ctx>.game_clock:main` | as 7 |
| 12 | fleet | `GameClockPersistenceAdapter.lockForProjection` | fleet's game clock cache | advisory xact lock `<ctx>.game_clock:main` | as 7 |
| 13 | fleet | `AircraftPersistenceAdapter.lockRegistrations` | registration unique per player on order | advisory xact lock per player; unique index backstop | first insert |
| 14 | fleet | `AircraftSpringDataRepository.findByIdForUpdate` | every aircraft change (cabin, assign, unassign, check, wallet answer, timeout) | `PESSIMISTIC_WRITE`; `ux_money_request_pending` backstop | existing row |
| 15 | fleet | `RouteReplicaSpringDataRepository.findByIdForShare` | assignment sees a route that is not being closed (ADR 0011) | `PESSIMISTIC_READ` (`FOR SHARE`), after the aircraft row (order: aircraft, then replica) | existing row, read-only use |
| 16 | fleet | `RouteReplicaSpringDataRepository.findByIdForUpdate` | replica open/close/category store | `PESSIMISTIC_WRITE` | existing row |
| 17 | fleet (new) | `RouteReplicaPersistenceAdapter.lockForReplication` | first insert of a replica row (open or tombstone) | advisory xact lock `fleet.route_replica:<route>`, before the row lock | was a bug, see D2 |
| 18 | fleet (new) | `AircraftSpringDataRepository.findOverdueForUpdateSkipLocked` | payment timeout claim | `FOR UPDATE OF a SKIP LOCKED`, batch ≤ 25 | queue/claim |
| 19 | fleet (new) | `AircraftSpringDataRepository.findByIdForUpdateSkipLocked` | worn-out check per aircraft | `FOR UPDATE SKIP LOCKED` | queue/claim |
| 20 | network | `RouteSpringDataRepository.findByIdForUpdate`, `findByDebitRequestIdForUpdate` | route close, wallet answer, timeout | `PESSIMISTIC_WRITE` | existing row |
| 21 | network | `RoutePersistenceAdapter.lockPair` | one pending/active route per player and airport pair | advisory xact lock `network.route.pair:<player>:<pair>`; `ux_route_open_pair` backstop | first insert |
| 22 | network | `HubSpringDataRepository.findByIdForUpdate` (in `RouteRequester`) | serialises route requests at one hub (discount count) | `PESSIMISTIC_WRITE` on the hub row, then the pair lock (order: hub row, then pair) | existing row used as a mutex for a count |
| 23 | network | `HubPersistenceAdapter.lockPlayerHubs` | one hub per airport, free first hub, price by count | advisory xact lock `network.hub.player:<player>`; `ux_hub_open_airport`, `ux_hub_free` backstop | first insert |
| 24 | network | `HubSpringDataRepository.findByDebitRequestIdForUpdate`, `RouteAuditSpringDataRepository.find…ForUpdate` | wallet answer, timeout | `PESSIMISTIC_WRITE` | existing row |
| 25 | network (new) | `Route/Hub/RouteAuditSpringDataRepository.findOverdueForUpdateSkipLocked` | payment timeout claim | `FOR UPDATE SKIP LOCKED`, batch ≤ 25 | queue/claim |
| 26 | network, fleet (new) | `libs/job-lease` `JobLeases.tryAcquire` | one replica scans per job at a time | `INSERT … ON CONFLICT DO UPDATE … WHERE locked_until < now` | conditional upsert (compare and set) |
| 27 | all (libs/outbox, Agent 1) | `ProcessedEventStore.markProcessed` | consumer inbox | PK `(consumer, event_id)` with insert-if-absent | unique index |
| 28 | all (libs/outbox, Agent 1) | `OutboxRelay` claim | outbox rows | `FOR UPDATE SKIP LOCKED` + lease/`lock_token` (Agent 1 replaces the `outbox-relay:<producer>` advisory lock) | queue/claim |
| 29 | libs/outbox (Agent 1) | `OutboxRelayScheduler` `synchronized start/stop/isRunning` | local executor lifecycle | Java monitor | not coordination; the one allowed `synchronized` |

Known unlocked reads (fine, pure reads or pre-checks repeated under the lock): `GetFleetService`,
`GetRoutesService`, `GetHubsService`, `QuoteRouteService`, `AssignAircraftService` first check,
`LogInService`, `RouteResolver.findById` (category lookup; `RouteCategoryStore` re-reads under
`FOR UPDATE` and only fills empty categories), the id listings of the jobs (claims happen per
row/batch with `SKIP LOCKED`), `AuditRequester` (inserts a new audit with a fresh id; nothing is
read and modified).

## D2. Read-modify-write audit result

Checked every `application/service` class that calls `save(`: auth `RegisterUserService`; player
`CreatePlayerForUserAccountService`, `UpdatePlayerProfileService`; wallet `CreditWalletService`,
`DebitWalletService`, `OpenWalletForPlayerService`; world `StartGameWorldService`; home-view
`Projector`, `ProjectFleetService`, `ProjectHubService`, `ProjectRouteService`,
`ProjectGameWorldService`; network `AuditRequester`, `CloseRouteService`,
`HandleWalletAnswerService`, `HubPurchaser`, `PaymentTimeoutService`, `RouteRequester`; fleet
`AircraftAssigner`, `CacheGameClockService`, `ClosedRouteUnassigner`, `ConfigureCabinService`,
`HandleWalletAnswerService`, `OrderAircraftService`, `PaymentTimeoutService`,
`ReplicateRoutesService`, `RequestCheckService`, `RouteCategoryStore`, `UnassignAircraftService`,
`WornOutService`. All load with a row lock or take the advisory lock before the existence check,
except one:

- **fleet `ReplicateRoutesService`**: when the replica row does not exist yet,
  `findByIdForUpdate` locks nothing, so `RouteOpened` and `RouteClosed` for the same route handled
  concurrently (consumer rebalance, two replicas) could both decide to insert. The PK made the
  loser fail and Kafka retried it, so no data was lost, but that is a check-then-insert without a
  lock. Fix: `RouteReplica.lockForReplication(routeId)` (advisory xact lock) before the row lock.
  Lock order: replica advisory key, then replica row.

## D3. Decisions on open points

- **Root `build.gradle.kts`**: the brief lists `settings.gradle.kts` and the two service build
  files; the root build must also list `:libs:job-lease` in `libraryModules` and give it the Boot
  BOM like `libs/outbox`, otherwise it has no Java toolchain or versions. Minimal edit, same
  pattern as outbox.
- **Jitter**: the jobs no longer use `@Scheduled`; `SchedulingConfig` (network, fleet) registers
  them with `ScheduledTaskRegistrar.addFixedDelayTask(new FixedDelayTask(job, interval,
  initialDelay))`, `initialDelay = interval + random(0 … interval)` from
  `JobSchedules.jitteredInitialDelay`. Reason: `@Scheduled` cannot take a random initial delay
  without SpEL tricks. `app.<ctx>.scheduling.enabled=false` still switches them off.
- **Lease duration** `JobSchedules.leaseDuration(interval) = min(2 × interval, 5 min)`.
- **`locked_by`**: a per-process UUID, prefixed with `spring.application.name` for readability
  (`network-service:6f1c…`), still unique per process; the column is 100 chars.
- **Release failure**: logged at WARN and ignored; the lease simply expires.
- **Payment-timeout APIs**: the job now calls a new batch method (`cancelOverdueBatch(kind, limit)`
  in network, `expireOverdueBatch(limit)` in fleet) that claims with `findOverdueForUpdateSkipLocked`
  inside its own transaction. The existing single-row methods (`cancelIfOverdue`, `expireIfOverdue`)
  and the read-only `overduePayments()` listing stay: they are correct (row lock + domain re-check),
  the application tests use them, and the listing is useful for diagnostics. The job no longer uses
  them.
- **Batch loop bound**: a job run processes at most 40 batches per kind (1000 rows) and stops early
  when a batch claims fewer rows than its limit, so a row that the domain re-check keeps pending
  cannot loop forever; the next run continues.
- **Worn-out**: the id paging stays (plain read); the per-aircraft transaction uses
  `findByIdForUpdateSkipLocked`; a skipped aircraft is checked again next run.
- **`requireNoTransaction()`**: a package-private `NoTransactionGuard` in each
  `adapter.out.world` package (two copies of ten lines) rather than a shared class: domain-core
  must stay free of Spring, `libs/outbox` is not mine, and job-lease is about jobs.
- **`@RemoteCall` placement**: on the outbound port interfaces `AirportCatalogue` and
  `RunwayCategories` (type level). The ArchUnit rule also treats any type implementing a
  `@RemoteCall` interface as remote.
- **DB timeouts**: `spring.datasource.hikari.connection-init-sql: SELECT set_config('lock_timeout',
  '5s', false), set_config('statement_timeout', '30s', false),
  set_config('idle_in_transaction_session_timeout', '30s', false)` in every service `application.yml`
  that has a datasource (auth, player, wallet, world, home-view, network, fleet). One statement, so
  it works with any driver mode. The URL is set per profile (`application-docker.yml`,
  `application-local.yml`) and in Testcontainers tests, so the URL `options` route would have to be
  repeated in many places; the Hikari init SQL applies to all of them. Gateway has no database.
  Flyway runs on the same pool, so a migration statement is also limited to 30 s; all current
  migrations are small seeds. A long future migration sets `SET LOCAL statement_timeout` itself.
- **HTTP mapping of lock/statement timeouts**: `PessimisticLockingFailureException` (covers
  `CannotAcquireLockException` for SQLSTATE 55P03 and deadlock 40P01) and `QueryTimeoutException`
  (57014) → **503** with `Retry-After: 1` and code `system.busy`. 503 rather than 409 because the
  request itself is fine and the same request will succeed later; 409 is kept for domain conflicts.
- **Exception translation**: persistence adapters are switched from `@Component` to
  `@Repository`, so Spring's `PersistenceExceptionTranslationPostProcessor` turns native-query
  failures (advisory locks, SKIP LOCKED queries through `EntityManager`) into
  `DataAccessException`s as well; Spring Data repositories already were. The web adapters may not
  import `jakarta.persistence` (ArchUnit), so they catch only `org.springframework.dao` types.
- **Kafka retry of lock timeouts**: the existing `DefaultErrorHandler` retries everything except
  the not-retryable list (deserialization, JSON, `UnprocessableEventException`,
  `InvariantViolationException`), so lock and statement timeouts are retried (5 attempts,
  exponential backoff 1 s → 30 s, then DLT). Confirmed by a new `KafkaConsumerConfigTest` per
  consuming service (fleet, home-view, network, player, wallet). auth and world consume nothing.
- **ArchUnit enforcement**: `NoRemoteCallInTransactionRulesTest` in all seven services with a
  database (gateway has no transactions, no persistence and no ArchUnit test; skipped). Rule 4's
  SQL-string and `synchronized`-block checks cannot be expressed in ArchUnit (it does not model
  string constants or monitor blocks), so they are a plain JUnit source scan
  (`CoordinationSourceRulesTest`) over `src/main/java`; ArchUnit covers the lock package,
  `@Version` and `synchronized` methods.

## D4. Decisions taken while building

- **Lease clock**: `JobLeases` uses `Clock.systemUTC()`, not the service's `Clock` bean. The
  integration tests move a `@Primary` test clock forward by hours for game logic; with that clock
  a released lease would end hours in the future and block the next run. Skew between replicas at
  worst lets two replicas scan at once, which `SKIP LOCKED` makes harmless.
- **`GetHubsService`**: the new ArchUnit rule flagged it (read-only `@Transactional` reads plus a
  `@RemoteCall` quote in one class). The reads are single queries on entities without lazy
  associations, so `@Transactional(readOnly = true)` was removed instead of splitting the class
  (the public `GetHubsQuery` port and its tests stay unchanged).
- **ArchUnit rule for jobs**: "a `@Scheduled` job has a lease" is checked as "classes with a
  `@Scheduled` method, or `Runnable` classes in `adapter.in.scheduling`, depend on `JobLeases`".
- **Fleet integration tests** were added to the existing `FleetServiceIntegrationTest` (it holds the
  containers and helpers); network got a new `CoordinationIntegrationTest` on the shared
  `NetworkIntegrationTestSupport`. Both include a check that the connection carries the timeouts.
- **ADR 0018 link**: ADR 0019 and ADR 0001 link to `0018-transactional-outbox-relay.md`. Agent 1
  owns ADR 0018 and its file name is not visible on this branch; if it differs, the link is fixed
  at merge.
- **Migration gaps**: on this branch fleet jumps V2 → V4 and network V4 → V6 (V3 / V5 are Agent 1's
  outbox migrations). Flyway accepts gaps on a fresh database; after the merge both exist. A
  database already migrated to V4/V6 *before* V3/V5 arrive would need `outOfOrder`; merge both
  rounds before deploying.
