# ADR 0019: Database-level coordination, job leases, no remote call in a transaction

- Status: accepted
- Date: 2026-12-12
- Amends: [ADR 0001](0001-pessimistic-locking.md) (withdraws the "relay's Kafka send" exception)
- Related: [ADR 0018](0018-outbox-relay-mini-transactions.md) (outbox relay with mini transactions, retry and dead state)
- Contract: [multi-instance hardening brief](../next/multi-instance-hardening-brief.md)

## Context

Every service may run as several replicas. Before this round the `@Scheduled` jobs
(`PaymentTimeoutJob` in network and fleet, `WornOutAircraftJob` in fleet) ran on every replica and
listed rows without claiming them; nothing stopped a future change from calling another service
inside a transaction (ADR 0001 even named an exception); and no connection had a `lock_timeout`, so
a stuck lock holder could pile up waiting connections. One read-modify-write (fleet's route replica
first insert) was not protected by a lock.

## Decision

### Rules (for all current and future code)

- **R1. Coordination lives in the database only.** Allowed: `SELECT … FOR UPDATE` (JPA
  `PESSIMISTIC_WRITE`) for an existing row; `pg_advisory_xact_lock` for a row that does not exist yet
  (uniqueness, first insert) with a fixed lock order; `FOR UPDATE SKIP LOCKED` for claiming work
  rows; unique indexes plus `INSERT … ON CONFLICT`; conditional `UPDATE … WHERE` (compare and set).
  Not allowed in service code: `synchronized` for business coordination,
  `java.util.concurrent.locks`, in-memory maps or queues as shared state, `@Version`, session-level
  advisory locks (`pg_advisory_lock`), a scheduled job without a lease.
- **R2. No network call inside a database transaction.** The only network peer inside a transaction
  is PostgreSQL: no HTTP (RestClient/WebClient/RestTemplate), no `KafkaTemplate`, nothing remote.
  Remote calls first, outside; then a short transaction. Work that must follow a commit is a
  callback that opens its own mini transaction.
- **R3. Every retry is bounded and spread out**: attempt counter, exponential backoff with jitter, a
  maximum, then a terminal state a human can see (outbox `DEAD`, ADR 0018; Kafka DLT, below).
- **R4. Each mini transaction does one thing** (claim / apply a result / cancel one batch), takes
  locks in the documented order, and is short.

### Job leases (`libs/job-lease`)

Table per service that has jobs (network `V6__create_job_lease.sql`, fleet `V4__create_job_lease.sql`):

```sql
CREATE TABLE job_lease (
    name         VARCHAR(100) PRIMARY KEY,
    locked_until TIMESTAMPTZ  NOT NULL,
    locked_by    VARCHAR(100) NOT NULL
);
```

- `JobLeases.tryAcquire(name, duration)`: its own `REQUIRES_NEW` mini transaction, one statement:
  `INSERT INTO job_lease (name, locked_until, locked_by) VALUES (:name, :until, :me) ON CONFLICT (name)
  DO UPDATE SET locked_until = :until, locked_by = :me WHERE job_lease.locked_until < :now RETURNING 1`.
  True when this process got the lease. `:me` is a per-process id `<spring.application.name>:<uuid>`.
- `JobLeases.release(name)`: mini transaction `UPDATE job_lease SET locked_until = :now WHERE name =
  :name AND locked_by = :me`.
- Leases use the system clock, not the service's `Clock` bean (a test clock moved for game logic
  must not strand a lease in the future). Clock skew between replicas can at worst let two replicas
  scan at once, which row-level `SKIP LOCKED` makes harmless.
- Lease duration = `min(2 × interval, 5 min)` (`JobSchedules.leaseDuration`). Jobs are registered
  by each service's `SchedulingConfig` as fixed-delay tasks with an initial delay of
  `interval + random(0 … interval)` (`JobSchedules.jitteredInitialDelay`), so replicas started
  together drift apart. `app.<ctx>.scheduling.enabled=false` switches them off (tests run them by
  hand).

A job is: `if (!leases.tryAcquire(name, lease)) return;` → work in mini transactions that claim
with `FOR UPDATE SKIP LOCKED` → `release` in `finally` (a failed release is logged; the lease then
expires). The lease only stops every replica from scanning at once; **correctness comes from the
row claims**, so an expired lease mid-run is harmless.

| job | lease name | interval (default) | claim |
|---|---|---|---|
| network `PaymentTimeoutJob` | `network.payment-timeout` | 30 s | per kind (route, hub, audit) `findOverdueForUpdateSkipLocked(cutoff, 25)` inside `PaymentTimeoutService.cancelOverdueBatch`; the domain re-checks (`cancelIfPaymentOverdue`); repeat while a batch is full, at most 40 batches per kind and run |
| fleet `PaymentTimeoutJob` | `fleet.payment-timeout` | 30 s | `findOverdueForUpdateSkipLocked(cutoff, 25)` (`FOR UPDATE OF a SKIP LOCKED` on `aircraft` joined to its pending request) inside `PaymentTimeoutService.expireOverdueBatch`; domain re-check `expireOverduePayment`; at most 40 batches per run; round 11 (ADR 0039): then a second claim on orders, `AircraftOrderSpringDataRepository.findOverdueForUpdateSkipLocked(cutoff, 25)` (`PAYMENT_PENDING`, index `ix_aircraft_order_pending_since`) inside `PaymentTimeoutService.expireOverdueOrderBatch`, separate transactions; domain re-check `AircraftOrder.expireOverduePayment`; at most 40 batches |
| fleet `WornOutAircraftJob` | `fleet.worn-out` | 1 min | pages assigned ids (plain read), then one transaction per aircraft with `findByIdForUpdateSkipLocked`; held elsewhere = skipped until next run; domain re-check `unassignIfWornOut` |
| fleet `DeliveryJob` (round 6, ADR 0020) | `fleet.delivery` (lease `JobSchedules.leaseDuration(interval)`, 2 × interval, at most 5 min) | 15 s (`app.fleet.delivery-check-interval`) | `findDeliveryDueForUpdateSkipLocked(now, 25)` inside `DeliveryService.deliverDueBatch`; domain re-check `deliver(now)` (state and due time); at most 40 batches per run; lease released in `finally`; registered with `JobSchedules.jitteredInitialDelay` |
| operations `SettlementJob` (round 7, ADR 0017) | `operations.settlement` (`JobSchedules.leaseDuration(interval)`) | 30 s (`app.operations.settlement-interval`) | `SettlementCursors.claimDueSkipLocked(after, lastCompleteDay, 25)` (native `… WHERE last_settled_game_day < :day AND player_id > :after ORDER BY player_id LIMIT 25 FOR UPDATE SKIP LOCKED`, keyset by player id) in a short claim transaction; then per player one mini transaction per game day: `findForUpdateSkipLocked(player)` (held elsewhere = skipped), domain re-check `SettlementCursor.nextStep`, insert the `DailyResult` (unique `(player_id, game_day)` backstop), advance the cursor; at most 8 steps per player and 40 claims per run; lease released in `finally`; registered with `JobSchedules.jitteredInitialDelay` |
| operations `StudyTimeoutJob` (round 7, ADR 0017) | `operations.study-timeout` | 15 s (`app.operations.study-timeout-interval`) | `MarketStudyRepository.findOverdueForUpdateSkipLocked(cutoff, 25)` inside `StudyTimeoutService.cancelOverdueBatch`; domain re-check `cancelIfPaymentOverdue`; at most 40 batches per run; lease released in `finally`; jittered initial delay |
| banking `InstallmentJob` (round 8, ADR 0027) | `banking.installments` (`JobSchedules.leaseDuration(interval)`) | 30 s (`app.banking.installment-interval`) | `LoanSpringDataRepository.claimDueSkipLocked(after, gameNow, 25)` (native `… WHERE status = 'ACTIVE' AND pending_request_id IS NULL AND next_attempt_at <= :gameNow AND loan_id > :after ORDER BY loan_id LIMIT 25 FOR UPDATE SKIP LOCKED`, keyset by loan id, index `ix_loan_due`) in a short claim transaction; then one mini transaction per loan: `findByIdForUpdateSkipLocked` (held elsewhere = skipped), domain re-check `requestInstallment(gameNow)`, installment row + `wallet.DebitRequested` together; request id v5 `loan:<id>:installment:<n>` and PK `(loan_id, installment_no)` backstops; at most 40 claims per run; lease released in `finally`; jittered initial delay |
| banking `PaymentTimeoutJob` (round 8, ADR 0027) | `banking.payment-timeout` | 15 s (`app.banking.payment-timeout-interval`; timeout `app.banking.payment-timeout`, 2 min) | `LoanSpringDataRepository.findPaymentOverdueForUpdateSkipLocked(cutoff, 5, 25)` (index `ix_loan_pending`) inside `PaymentTimeoutService.timeOutBatch`; domain re-check `timeOutPayment` (disbursement re-sent with the same id at most 5 times, installment timed out, repayment cancelled); at most 40 batches per run; lease released in `finally`; jittered initial delay |
| research `BudgetJob` (round 8, ADR 0026) | `research.budget` (`JobSchedules.leaseDuration(interval)`) | 30 s (`app.research.budget.interval`) | `ResearchCursorSpringDataRepository.claimDueSkipLocked(after, today, 25)` (native, keyset by player id, `FOR UPDATE SKIP LOCKED`) in a short claim transaction; then per player one mini transaction per game day: `findForUpdateSkipLocked(player)` (held elsewhere = skipped), plain read of the lab level, `wallet.CreditRequested` and the cursor update together; request id v5 `research:<playerId>:<gameDay>` backstops; at most 7 days caught up; at most 40 claims per run; lease released in `finally`; jittered initial delay |
| research `CompletionJob` (round 8, ADR 0026) | `research.completion` | 15 s (`app.research.completion-interval`) | `PlayerResearchSpringDataRepository.claimCompletionDueSkipLocked(after, now, 25)` (`FOR UPDATE OF p SKIP LOCKED` on `player_research` with a due `IN_PROGRESS` child) in a short claim transaction; then per player `findForUpdateSkipLocked`, domain re-check, `ResearchCompleted` through the outbox; at most 40 batches per run |
| research `PaymentTimeoutJob` (round 8, ADR 0026) | `research.payment-timeout` | 15 s (`app.research.payment-timeout-interval`; timeout `app.research.payment-timeout`, 2 min) | research: `PlayerResearchSpringDataRepository.claimPaymentOverdueSkipLocked(after, cutoff, 25)` then `findForUpdateSkipLocked`; Lab: `LabConversionSpringDataRepository.claimOverdueSkipLocked(after, cutoff, 25)` then `findForUpdateSkipLocked`; domain re-check; at most 40 batches per run |
| progression `RankingJob` (round 9, ADR 0030) | `progression.ranking` (`JobSchedules.leaseDuration(interval)`) | 30 s (`app.progression.ranking-interval`) | `ranking_cursor` (one row) `FOR UPDATE SKIP LOCKED`; builds the snapshot of the day before the current game day, at most two days per run (catch-up skips older days, logged); one mini transaction per day; snapshot PK `game_day` backstop |
| progression `RankPublishJob` (round 9, ADR 0030) | `progression.rank-publish` (`JobSchedules.leaseDuration(interval)`) | 5 s (`app.progression.rank-publish-interval`) | `ranking_entry` `published = false` `FOR UPDATE SKIP LOCKED LIMIT 25` → `RankRecorded` outbox rows → `published = true`, one mini transaction per batch |
| staff `PayrollJob` (round 10, ADR 0035) | `staff.payroll` (`JobSchedules.leaseDuration(interval)`) | 30 s (`app.staff.payroll-interval`; CI 5 s) | `PayrollSpringDataRepositories.Cursors.claimDueSkipLocked(after, lastCompleteDay, 25)` (native `… WHERE (last_paid_game_day IS NULL OR last_paid_game_day < :day) AND player_id > :after ORDER BY player_id LIMIT 25 FOR UPDATE SKIP LOCKED`, keyset by player id) in a short claim transaction; then per player one mini transaction for one game day: `findForUpdateSkipLocked(player)` (held elsewhere = skipped), domain re-check `PayrollCursor.payNext`, `payroll_day` insert (PK `(player_id, game_day)` and request id v5 `staff.payroll:<playerId>:<gameDay>` backstops) and `wallet.DebitRequested` together; at most one older day caught up (older skipped, logged); at most 40 claims per run; lease released in `finally`; jittered initial delay |
| staff `HiringTimeoutJob` (round 10, ADR 0035) | `staff.hiring-timeout` | 15 s (`app.staff.payment-timeout-interval`; timeout `app.staff.payment-timeout`, 2 min) | `WorkforceSpringDataRepositories.Workforces.findWithOverdueHiringForUpdateSkipLocked(cutoff, 25)` (`FOR UPDATE OF w SKIP LOCKED` on `workforce` joined to its `PAYMENT_PENDING` hiring) inside `HiringTimeoutService.timeOutBatch`; domain re-check `timeOutHiring`; at most 40 batches per run; round 12 ([ADR 0041](0041-staff-training-and-managers.md)): a second claim under the same lease after the hiring batches, `Workforces.findWithOverdueTrainingForUpdateSkipLocked(cutoff, 25)` (`FOR UPDATE OF w SKIP LOCKED` on `workforce` joined to its `PAYMENT_PENDING` training, index `ix_training_request_pending`) inside `TrainingTimeoutService.timeOutTrainingBatch`, domain re-check `timeOutTraining`, at most 40 batches; lease released in `finally`; jittered initial delay |
| fleet `OrderFulfilmentJob` (round 11, ADR 0039) | `fleet.order-fulfilment` (`JobSchedules.leaseDuration(interval)`) | 15 s (`app.fleet.order-fulfilment-interval`; compose `FLEET_ORDER_FULFILMENT_INTERVAL`) | `AircraftOrderSpringDataRepository.claimPaidSkipLocked(after, 25)` (native `… WHERE status = 'PAID' AND order_id > :after ORDER BY order_id LIMIT 25 FOR UPDATE SKIP LOCKED`, keyset by order id, index `ix_aircraft_order_paid`) in a short claim transaction; then one mini transaction per aircraft: `findByIdForUpdateSkipLocked(order)` (held elsewhere = skipped), domain re-check `hasAircraftToCreate`, registration lock, insert-only `Aircraft` with id v5 `order:<orderId>:<n>` (PK backstop), `created += 1`; at most 40 aircraft per run; lease released in `finally`; jittered initial delay |
| cargo `CargoSettlementJob` (round 13, ADR 0044) | `cargo.settlement` (`JobSchedules.leaseDuration(interval)`) | 30 s (`app.cargo.settlement-interval`; compose `CARGO_SETTLEMENT_INTERVAL`) | `CargoCursorSpringDataRepository.claimDueSkipLocked(after, lastCompleteDay, 25)` (native `… WHERE next_game_day <= :day AND player_id > :after ORDER BY player_id LIMIT 25 FOR UPDATE SKIP LOCKED`, keyset by player id) in a short claim transaction; then one mini transaction per player for the last complete game day: `findForUpdateSkipLocked(player)` (held elsewhere = skipped), domain re-check `CargoCursor.dueDay`, the `cargo_day` row (PK `(player_id, game_day)` backstop), its wallet command and the moved cursor; at most 40 batches per run |

### Database settings

Every service connection (`spring.datasource.hikari.connection-init-sql` in each `application.yml`):
`lock_timeout = 5s`, `statement_timeout = 30s`, `idle_in_transaction_session_timeout = 30s`. A
transaction that waits on something remote by mistake is killed instead of holding locks.

- HTTP: `PessimisticLockingFailureException` (lock timeout 55P03, deadlock 40P01) and
  `QueryTimeoutException` (57014) → **503** `system.busy` with `Retry-After: 1`. Persistence adapters
  are `@Repository`, so native-query failures are translated too.
- Kafka listeners: the `DefaultErrorHandler` retries everything except the poison list
  (deserialization, JSON, `UnprocessableEventException`, `InvariantViolationException`), so lock and
  statement timeouts are retried: 5 attempts, exponential backoff 1 s → 30 s, then
  `<topic>.<group>.dlt` (`KafkaConsumerConfigTest` in every consuming service).
- Flyway uses the same pool: a migration statement is limited to 30 s too. A long migration sets
  `SET LOCAL statement_timeout` itself.

### Enforcement

1. `@RemoteCall` (`libs/domain-core`, `com.airlinemanager.domaincore.RemoteCall`, runtime retention,
   type or method) on every outbound port that leaves the process: `AirportCatalogue` (network),
   `RunwayCategories` (fleet).
2. `NoRemoteCallInTransactionRulesTest` (ArchUnit) in every service with a database: classes in
   `..application.service..` with a `@Transactional` method must not depend on a `@RemoteCall` type
   (or an implementation of one) or on `KafkaTemplate`, `KafkaOperations`, `RestClient`,
   `RestTemplate`, `WebClient`; classes that use those clients carry no `@Transactional`;
   `@KafkaListener` classes depend on no remote type; no `java.util.concurrent.locks`, no
   `@Version`, no `synchronized` methods; scheduled jobs depend on `JobLeases`.
3. Run-time guard: `WorldAirportCatalogue` and `WorldRunwayCategories` call
   `NoTransactionGuard.requireNoTransaction()` first (before the cache):
   `TransactionSynchronizationManager.isActualTransactionActive()` →
   `IllegalStateException("Remote call inside a database transaction")`. Catches what ArchUnit cannot
   see (a non-transactional bean called from a transactional one). Unit test per adapter.
4. `CoordinationSourceRulesTest` (source scan of `src/main/java`, per service): no
   `pg_advisory_lock(` / `pg_try_advisory_lock(` (session-level locks) and no `synchronized`.
   `OutboxRelayScheduler`'s `synchronized` lifecycle methods live in `libs/outbox`, which the
   services do not scan; they are local thread management and the one allowed exception.

Applying the rule found one violation: `GetHubsService` had `@Transactional(readOnly = true)` reads
next to the remote hub quote. The reads are single queries without lazy associations, so the
transactions were dropped.

### Lock inventory

Round 6 rows (ADR 0020, 0021) were written by the calendar agent; the ADR 0020 rows follow the
delivery agent's lock-site table (`docs/decisions/agent-delivery.md`, D2). Every round 6 class takes
the aircraft row only, or the aircraft row then the replica share lock as in 6a: no new lock order.

Classification: existing row → row lock; first insert / unique across rows → advisory xact lock (or
a unique index with `ON CONFLICT` where that is enough); queue/claim → `SKIP LOCKED`.

| service | site | protects | mechanism | why |
|---|---|---|---|---|
| auth | `UserAccountPersistenceAdapter.lockForRegistration` | username and email unique on registration | advisory xact lock `identity.username`, then `identity.email` (fixed order); unique indexes as backstop | first insert |
| player | `PlayerPersistenceAdapter.lockForCreation` | one player per user account | advisory xact lock `player.create`; PK backstop | first insert |
| player | `PlayerSpringDataRepository.findByIdForUpdate` | profile update | `PESSIMISTIC_WRITE` | existing row |
| wallet | `WalletPersistenceAdapter.lockForOpening` | one wallet per player | advisory xact lock `wallet.open`; PK backstop | first insert |
| wallet | `WalletSpringDataRepository.findByIdForUpdate` | balance under concurrent debit/credit; request-log replay | `PESSIMISTIC_WRITE`, before the request-log lookup | existing row |
| world | `GameWorldPersistenceAdapter.lockForStart` | the game world starts once | advisory xact lock `world.start` | first insert |
| home-view | `Home{Dashboard,Route,Hub,Fleet,Operations}PersistenceAdapter.lockForProjection`, `GameClockPersistenceAdapter.lockForProjection` | projection rows (may not exist yet) | advisory xact lock per player / route / hub / `main` (`home.*`) | the row may be absent; one key covers both cases |
| fleet | `GameClockPersistenceAdapter.lockForProjection` | fleet's game clock cache | advisory xact lock `fleet.game_clock:main` | as above |
| fleet | `AircraftPersistenceAdapter.lockRegistrations` | registration unique per player | advisory xact lock `fleet.registration`; unique index backstop | first insert |
| fleet | `AircraftSpringDataRepository.findByIdForUpdate` (`findByRequestIdForUpdate`) | every aircraft change | `PESSIMISTIC_WRITE`; `ux_money_request_pending` backstop | existing row |
| fleet | `RouteReplicaSpringDataRepository.findByIdForShare` | an assignment cannot miss a route closure | `FOR SHARE`, after the aircraft row (order: aircraft, then replica) | existing row, read-only use |
| fleet | `RouteReplicaSpringDataRepository.findByIdForUpdate` | replica open/close/categories | `PESSIMISTIC_WRITE` | existing row |
| fleet | `RouteReplicaPersistenceAdapter.lockForReplication` (new) | first insert of a replica row (open or tombstone) | advisory xact lock `fleet.route_replica`, then the row lock | first insert; was a check-then-insert without a lock |
| fleet | `AircraftSpringDataRepository.findOverdueForUpdateSkipLocked`, `findByIdForUpdateSkipLocked` (new) | payment timeout and worn-out claims | `FOR UPDATE [OF a] SKIP LOCKED` | queue/claim |
| fleet | `AircraftAssigner.assign` / `reschedule` (round 6, ADR 0021) | an assignment and a reschedule of one aircraft; its `scheduled_departure` rows | the aircraft row `PESSIMISTIC_WRITE` (`findByIdForUpdate`), then the replica `FOR SHARE` (order unchanged: aircraft, then replica); the departure rows are child rows written only under the parent row lock, PK `(aircraft_id, minute_of_week)` backstop | existing row; no new lock |
| fleet | `AircraftSpringDataRepository.findDeliveryDueForUpdateSkipLocked` (via `AircraftRepository.findDeliveryDueForUpdateSkipLocked(now, limit)`; round 6, ADR 0020) | each `IN_DELIVERY` aircraft due at `now` is delivered by exactly one replica | native `… WHERE status = 'IN_DELIVERY' AND delivery_due_at <= :now ORDER BY delivery_due_at, aircraft_id LIMIT :limit FOR UPDATE SKIP LOCKED`, at most 25 rows, inside the `fleet.delivery` lease; index `ix_aircraft_delivery_due`; domain re-check `deliver(now)` | queue/claim |
| fleet | `SellAircraftService.sell` → `AircraftSpringDataRepository.findByIdForUpdate` (existing site, new caller; round 6, ADR 0020) | sale against assignment, schedule, cabin change, check request and the wallet listener on the same aircraft; the `minValue` price guard (compare-and-set) runs under this lock | `PESSIMISTIC_WRITE` on the aircraft row; backstops `ux_money_request_pending` and `ux_money_request_sale` (one sale per aircraft) | existing row |
| fleet | `JobLeases.tryAcquire("fleet.delivery")` (`DeliveryJob`; round 6, ADR 0020) | one replica scans for due deliveries | lease upsert, as the other jobs | conditional upsert |
| network | `Route/Hub/RouteAuditSpringDataRepository.findByIdForUpdate`, `findByDebitRequestIdForUpdate` | close, wallet answer, single-row timeout | `PESSIMISTIC_WRITE` | existing row |
| network | `RouteRequester`: hub `findByIdForUpdate`, then `RoutePersistenceAdapter.lockPair` | discount count per hub; one pending/active route per pair | hub row `FOR UPDATE`, then advisory xact lock `network.route.pair` (order: hub row, then pair); `ux_route_open_pair` backstop | existing row as mutex for a count; first insert |
| network | `HubPersistenceAdapter.lockPlayerHubs` | one hub per airport, free first hub, price by count | advisory xact lock `network.hub.player`; `ux_hub_open_airport`, `ux_hub_free` backstop | first insert |
| network | `Route/Hub/RouteAuditSpringDataRepository.findOverdueForUpdateSkipLocked` (new) | payment timeout claim | `FOR UPDATE SKIP LOCKED`, ≤ 25 rows | queue/claim |
| network, fleet | `JobLeases.tryAcquire` (new) | one scanning replica per job | `INSERT … ON CONFLICT DO UPDATE … WHERE locked_until < now` | conditional upsert |
| operations | `RouteMarketPersistenceAdapter.lockForReplication` (round 7, ADR 0017) | first insert of a route market (open or tombstone) | advisory xact lock `operations.route_market:<routeId>`, then the row (`findByIdForUpdate`); PK backstop | first insert |
| operations | `RouteMarketSpringDataRepository.findByIdForUpdate` | close a market; change fares (cooldown and history under the row lock; `fares_history` child rows written only under it) | `PESSIMISTIC_WRITE` | existing row |
| operations | `SettlementCursorPersistenceAdapter.lockForCreation` | one settlement cursor per player, inserted by the player's first `RouteOpened` | advisory xact lock `operations.cursor:<playerId>`, taken after the market lock (order: market, then cursor); PK backstop | first insert |
| operations | `FlownAircraftPersistenceAdapter.lockAircraft` + `FlownAircraftSpringDataRepository.findOpenForUpdate` | at most one open segment per aircraft; close-then-open on assign, close on unassign | advisory xact lock `operations.aircraft:<aircraftId>` (the open row may not exist), then the open segment `PESSIMISTIC_WRITE`; partial unique index `ux_flown_aircraft_open` backstop | first insert / existing row |
| operations | `GameClockPersistenceAdapter.lockForProjection` | operations' game clock cache | advisory xact lock `operations.game_clock:main` | the row may be absent |
| operations | `SettlementCursorSpringDataRepository.claimDueSkipLocked`, `findForUpdateSkipLocked` | each player-day is settled by exactly one replica | native `FOR UPDATE SKIP LOCKED` (claim ≤ 25, then one cursor per day), domain re-check, unique `ux_daily_result_player_day` backstop | queue/claim |
| operations | `DailyResultSpringDataRepository.findByRequestIdForUpdate`, then (rejection only) `SettlementCursorSpringDataRepository.findForUpdate` | a wallet answer resolves a day once; a refused loss is added to the cursor once | `PESSIMISTIC_WRITE` on the result row, then the cursor row (order: result, then cursor; settlement holds a cursor and only inserts results, so no cycle) | existing row |
| operations | `MarketStudySpringDataRepository.findByDebitRequestIdForUpdate` | a wallet answer completes, cancels or refunds a study once | `PESSIMISTIC_WRITE`; `ux_market_study_debit` backstop | existing row |
| operations | `MarketStudySpringDataRepository.findOverdueForUpdateSkipLocked` | study payment timeout claim | native `FOR UPDATE SKIP LOCKED`, ≤ 25 rows, inside the `operations.study-timeout` lease | queue/claim |
| operations | `JobLeases.tryAcquire("operations.settlement" \| "operations.study-timeout")` | one scanning replica per job | lease upsert, as the other jobs | conditional upsert |
| banking | `LoanPersistenceAdapter.lockPlayer` (round 8, ADR 0027) | a player's loans as a whole: the limit per bank (outstanding + principal), "no new loan while defaulted", one money request in flight per loan | advisory xact lock `banking.player:<playerId>`, taken first by taking a loan, a repayment, a shortening and a wallet answer (order: player, then loan row); unique `disburse_request_id` and PK backstops | sum over rows / first insert |
| banking | `LoanSpringDataRepository.findByIdForUpdate` | repayment, shortening, a wallet answer on one loan; `installment` / `repayment` child rows written only under it | `PESSIMISTIC_WRITE`, after the player lock | existing row |
| banking | `LoanSpringDataRepository.claimDueSkipLocked`, `findByIdForUpdateSkipLocked` | each installment is requested by exactly one replica | native `FOR UPDATE SKIP LOCKED` (claim ≤ 25, then one loan per transaction), domain re-check; the job takes no player lock (it never waits for one while holding a loan row) | queue/claim |
| banking | `LoanSpringDataRepository.findPaymentOverdueForUpdateSkipLocked` | payment timeout claim | native `FOR UPDATE SKIP LOCKED`, ≤ 25 rows, inside the `banking.payment-timeout` lease | queue/claim |
| banking | `UnlockedBankSpringDataRepository.insertIfAbsent` | one replica row per player and bank | `INSERT … ON CONFLICT (player_id, bank_id) DO NOTHING` | unique index |
| banking | `GameClockPersistenceAdapter.lockForProjection` | banking's game clock cache | advisory xact lock `banking.game_clock:main` | the row may be absent |
| banking | `JobLeases.tryAcquire("banking.installments" \| "banking.payment-timeout")` | one scanning replica per job | lease upsert, as the other jobs | conditional upsert |
| research | `PlayerResearchPersistenceAdapter.lockForCreation` (round 8, ADR 0026) | one profile and one budget cursor per player, inserted by `PlayerCreated` or lazily by the first start / Lab request | advisory xact lock `research.cursor:<playerId>`, then inserts if absent (PK backstops); always before the row lock | first insert |
| research | `PlayerResearchSpringDataRepository.findForUpdate` | start, wallet answers on a research payment; `research_progress` and `research_payment` child rows written only under it; one active research per player (partial unique index backstop) | `PESSIMISTIC_WRITE` (a wallet answer finds the player by `requestId` with a plain read, then locks and re-finds the payment) | existing row |
| research | `PlayerResearchSpringDataRepository.claimCompletionDueSkipLocked`, `claimPaymentOverdueSkipLocked`, `findForUpdateSkipLocked` | each completion and payment timeout is handled by exactly one replica | native `FOR UPDATE [OF p] SKIP LOCKED`, claim ≤ 25, then one player per transaction, domain re-check | queue/claim |
| research | `ResearchCursorSpringDataRepository.claimDueSkipLocked`, `findForUpdateSkipLocked` | each player-day's budget is credited by exactly one replica | native `FOR UPDATE SKIP LOCKED`, claim ≤ 25; request id v5 backstop | queue/claim |
| research | `LabConversionPersistenceAdapter.lockForCreation` | one live Lab conversion per player and game day | advisory xact lock `research.lab:<playerId>`; partial unique index `(player_id, game_day) WHERE status <> 'CANCELLED'` backstop | first insert / unique across rows |
| research | `LabConversionSpringDataRepository.findByRequestIdForUpdate` | a wallet answer moves a conversion once | `PESSIMISTIC_WRITE` by debit or credit request id | existing row |
| research | `LabConversionSpringDataRepository.claimOverdueSkipLocked`, `findForUpdateSkipLocked` | Lab payment timeout claim | native `FOR UPDATE SKIP LOCKED`, ≤ 25 rows, inside the `research.payment-timeout` lease | queue/claim |
| research | `GameClockPersistenceAdapter.lockForProjection` | research's game clock cache | advisory xact lock `research.game_clock:main` | the row may be absent |
| research | `JobLeases.tryAcquire("research.budget" \| "research.completion" \| "research.payment-timeout")` | one scanning replica per job | lease upsert, as the other jobs | conditional upsert |
| fleet | `PlayerUnlockedModelSpringDataRepository.insertIfAbsent` (via `ModelUnlocksPersistenceAdapter.unlock`; round 8, ADR 0028) | one unlock row per player and model | `INSERT … ON CONFLICT (player_id, model_id) DO NOTHING`; the order guard reads the rows without a lock (an unlock is never taken back) | unique index |
| fleet | `OrderFulfilmentService.fulfilNext` (round 11, ADR 0039) | one aircraft per step of a paid order; each aircraft created once | lock order: the order row `FOR UPDATE SKIP LOCKED` (`AircraftOrderSpringDataRepository.findByIdForUpdateSkipLocked`), then advisory xact lock `fleet.registration` (`lockRegistrations`), then the new aircraft row (insert-only `AircraftPersistenceAdapter.insert`, PK = v5 `order:<orderId>:<n>` backstop) | existing row, then first insert |
| fleet | `AircraftOrderSpringDataRepository.claimPaidSkipLocked`, `findOverdueForUpdateSkipLocked` (round 11) | each paid order fulfilled and each overdue order timed out by one replica | native `FOR UPDATE SKIP LOCKED`, ≤ 25 rows, inside the `fleet.order-fulfilment` / `fleet.payment-timeout` leases; domain re-check | queue/claim |
| fleet | `AircraftOrderSpringDataRepository.findByRequestIdForUpdate` (round 11) | a wallet answer moves an order once | `PESSIMISTIC_WRITE` by `request_id` (UNIQUE), only after the aircraft lookup by request id found nothing (order: aircraft lookup, then order; one row changed) | existing row |
| fleet | `PurchaseDiscountCapSpringDataRepository.insertIfAbsent` + `findByIdForUpdate` (via `DiscountCapsPersistenceAdapter.lockOrCreate`; round 11) | the player's purchase discount cap (largest wins) | `INSERT … ON CONFLICT (player_id) DO NOTHING` with the base cap, then `PESSIMISTIC_WRITE`; quotes and orders read it without a lock (a cap only grows) | first insert, then existing row |
| fleet | `JobLeases.tryAcquire("fleet.order-fulfilment")` (round 11) | one scanning replica for paid orders | lease upsert, as the other jobs | conditional upsert |
| operations | `PlayerStudyDiscountSpringDataRepository.insertIfAbsent` + `findByIdForUpdate` (via `StudyDiscountPersistenceAdapter.lockOrCreate`; round 8, ADR 0028) | the player's discount totals (larger wins, older `completedAt` ignored) | `INSERT … ON CONFLICT (player_id) DO NOTHING`, then `PESSIMISTIC_WRITE`; a study request reads the row without a lock (a discount never goes down) | first insert, then existing row |
| progression | `StandingPersistenceAdapter.lockFirstInsert` + `StandingSpringDataRepository.findByIdForUpdate` (round 9, ADR 0030) | a player's standing (≤ 14 days, stars) under concurrent results | advisory xact lock `progression.standing:<playerId>` only when the row is absent, then `PESSIMISTIC_WRITE`; PK backstop | first insert, then existing row |
| progression | `CharacteristicPointsSpringDataRepository.insertGrantIfAbsent`, `CharacteristicPointsPersistenceAdapter.lockFirstInsert`, `findByIdForUpdate` | a research grants its points once; the pool and the five totals (steps, cap) | grant `INSERT … ON CONFLICT (player_id, research_id) DO NOTHING`, then advisory xact lock `progression.points:<playerId>` (absent row) and `PESSIMISTIC_WRITE` | unique index, then existing row |
| progression | `PlayerNameSpringDataRepository.upsertIfNewer` | display names for the ranking | `INSERT … ON CONFLICT (player_id) DO UPDATE … WHERE event_at < EXCLUDED.event_at` | conditional upsert |
| progression | `RankingSpringDataRepositories.Cursors.claimSkipLocked`, `Entries.claimUnpublishedSkipLocked` | one replica builds a day's snapshot; each `RankRecorded` is published once | native `FOR UPDATE SKIP LOCKED` (cursor row; ≤ 25 entries), inside the job leases | queue/claim |
| progression | `GameClockPersistenceAdapter.lockForProjection` | progression's game clock cache | advisory xact lock `progression.game_clock:main` | the row may be absent |
| progression | `JobLeases.tryAcquire("progression.ranking" \| "progression.rank-publish")` | one scanning replica per job | lease upsert, as the other jobs | conditional upsert |
| operations | `SpendingLevelPersistenceAdapter.findNewestForUpdate`, `lockFirstChange` (round 9, ADR 0031) | one spending change per cooldown; the newest row decides | newest row `FOR UPDATE`; with no row, advisory xact lock `operations.spending:<playerId>` and re-read | existing row / first insert |
| operations | `LoanChargeSpringDataRepository.insertIfAbsent` + `findByIdForUpdate` (round 9, ADR 0031) | one loan-charge replica per loan; terms in event order | `INSERT … ON CONFLICT (loan_id) DO NOTHING`, then `PESSIMISTIC_WRITE` | unique index, then existing row |
| operations | `CharacteristicAllocationSpringDataRepository.raise` (round 9, ADR 0031) | the replicated total of each characteristic only grows | `INSERT … ON CONFLICT (player_id, characteristic) DO UPDATE … WHERE total < EXCLUDED.total` | conditional upsert (compare-and-set) |
| staff | `WorkforcePersistenceAdapter.findByIdForUpdate`, `lockFirstInsert` (round 10, ADR 0035) | one workforce per player; jobs, hiring and retirement serialised per player | workforce row `PESSIMISTIC_WRITE`; with no row, advisory xact lock `staff.workforce:<playerId>` and re-read, then insert (PK backstop) | existing row / first insert |
| staff | `StaffedAssetSpringDataRepository.insertIfAbsent` + `findForUpdate` (round 10) | one replica row per asset; a removal before its open leaves a tombstone | `INSERT … ON CONFLICT (kind, asset_id) DO NOTHING`, then `PESSIMISTIC_WRITE`, under the workforce lock | unique index, then existing row |
| staff | hiring requests (round 10) | at most one hiring waits for the wallet per player | partial unique index on `hiring_request (player_id) WHERE status = 'PAYMENT_PENDING'`, under the workforce lock | unique index |
| staff | `PayrollSpringDataRepositories.Cursors.insertIfAbsent`, `findForUpdate` (round 10) | one payroll cursor per player; wallet answers change it in order | `INSERT … ON CONFLICT DO NOTHING` (with the workforce); answers `PESSIMISTIC_WRITE` on the cursor | unique index, then existing row |
| staff | `PayrollSpringDataRepositories.Cursors.claimDueSkipLocked`, `findForUpdateSkipLocked`; `Workforces.findWithOverdueHiringForUpdateSkipLocked` (round 10) | each player-day is paid once; each overdue hiring timed out once | native `FOR UPDATE SKIP LOCKED` (≤ 25), inside the job leases; `payroll_day` PK backstop | queue/claim |
| staff | training requests (round 12, ADR 0041) | at most one training waits for the wallet per player; training rows change only under their workforce | partial unique index `ux_training_request_one_pending` on `training_request (player_id) WHERE status = 'PAYMENT_PENDING'`; the workforce row `PESSIMISTIC_WRITE` first, then its training rows (one lock root per player: hiring, training, retirement, jobs and wallet answers serialised) | unique index |
| staff | `Workforces.findWithOverdueTrainingForUpdateSkipLocked` (round 12, ADR 0041) | each overdue training timed out once | native `FOR UPDATE OF w SKIP LOCKED` (≤ 25), inside the `staff.hiring-timeout` lease; domain re-check | queue/claim |
| staff | `ResearchPerkSpringDataRepository.insertIfAbsent` + `findForUpdate` (round 13, ADR 0045) | one perk row per player; each total only grows | `INSERT … ON CONFLICT (player_id) DO NOTHING`, then `PESSIMISTIC_WRITE`; inbox by `eventId` first; the workforce is not locked in this transaction | unique index, then existing row |
| staff | `ApplyResearchPerksService` (round 13, ADR 0045) | the payroll follows the perks; `WorkforceChanged` once | the workforce row `PESSIMISTIC_WRITE`, then a plain read of `research_perk`, in a second transaction run on every delivery; every use case that prices with perks reads them after the same workforce lock | existing row |
| staff | `GameClockPersistenceAdapter.lockForProjection` (round 10) | staff's game clock cache | advisory xact lock `staff.game_clock:main` | the row may be absent |
| staff | `JobLeases.tryAcquire("staff.payroll" \| "staff.hiring-timeout")` (round 10) | one scanning replica per job | lease upsert, as the other jobs | conditional upsert |
| cargo | `CargoRouteSpringDataRepository.insertIfAbsent` + `findForUpdate` (round 13, ADR 0044) | one cargo market per route; a close before its open leaves a tombstone; rate changes serialised per route | `INSERT … ON CONFLICT (route_id) DO NOTHING`, else the route row `PESSIMISTIC_WRITE`; rate rows are written only under it | unique index, then existing row |
| cargo | `FreighterSegmentPersistenceAdapter.lockAircraft`, `findOpenForUpdate` (round 13) | one open segment per freighter | advisory xact lock `cargo.aircraft:<aircraftId>`, then the open segment `PESSIMISTIC_WRITE`; partial unique index `ux_freighter_segment_open` | the row may be absent |
| cargo | `CargoServicesPersistenceAdapter.findOrCreateForUpdate` (round 13) | one services row per player; changes of the six services serialised, so the published penalty is right | `cargo_services` row `PESSIMISTIC_WRITE`; with no row, advisory xact lock `cargo.services:<playerId>` and re-read, then insert | existing row / first insert |
| cargo | `CargoUnlockSpringDataRepository.insertIfAbsent`, `CargoCursorSpringDataRepository.insertIfAbsent` (round 13) | one unlock row per player and ref; one settlement cursor per player | `INSERT … ON CONFLICT DO NOTHING`, unlock rows, then the cursor | unique index |
| cargo | `CargoCursorSpringDataRepository.claimDueSkipLocked`, `findForUpdateSkipLocked` (round 13) | each player-day is settled once | native `FOR UPDATE SKIP LOCKED` (≤ 25); `cargo_day` PK as the backstop | work claim |
| cargo | `CargoDaySpringDataRepository.findByRequestIdForUpdate` (round 13) | a cargo day's wallet answer is applied once | the day row `PESSIMISTIC_WRITE` | existing row |
| cargo | `GameClockPersistenceAdapter.lockForProjection` (round 13) | cargo's game clock cache | advisory xact lock `cargo.game_clock:main` | the row may be absent |
| cargo | `JobLeases.tryAcquire("cargo.settlement")` (round 13) | one scanning replica | lease upsert, as the other jobs | conditional upsert |
| operations | `PayrollRateSpringDataRepository.insertIfAbsent` + `findByIdForUpdate` (round 10, ADR 0036) | one payroll replica row per player; the newer `changedAt` wins | `INSERT … ON CONFLICT (player_id) DO NOTHING`, then `PESSIMISTIC_WRITE` | unique index, then existing row |
| operations | `ServiceSettingPersistenceAdapter.findNewestForUpdate`, `lockFirstChange` (round 11, ADR 0038) | one change of a service per cooldown; the newest row per (player, service) decides | newest row of the service `FOR UPDATE`; with no row, advisory xact lock `operations.service:<playerId>:<serviceId>` and re-read; PK `(player_id, service_id, effective_from_game_day)` backstop; unlocks read without a lock (never taken back) | existing row / first insert |
| operations | `ServiceUnlockSpringDataRepository.insertIfAbsent` (round 11, ADR 0038) | one unlock replica row per player, service and side | `INSERT … ON CONFLICT (player_id, service_id, side) DO NOTHING`, never updated | unique index |
| operations | `TrainingPointsSpringDataRepository.insertIfAbsent` + `findForUpdate` (round 12, ADR 0041) | one training points row per player and effective game day; the newer `changedAt` wins | `INSERT … ON CONFLICT (player_id, effective_from_game_day) DO NOTHING`, then that row `PESSIMISTIC_WRITE`; inbox by `eventId` | unique index, then existing row |
| operations | `DemandPenaltySpringDataRepository.insertIfAbsent` + `findForUpdate` (round 13, ADR 0045) | one demand penalty row per player and effective game day; the newer `changedAt` wins | `INSERT … ON CONFLICT (player_id, effective_from_game_day) DO NOTHING`, then that row `PESSIMISTIC_WRITE`; inbox by `eventId` first | unique index, then existing row |
| banking | `ExtendLoanService` (round 10, ADR 0036) | an extension and the loan's other changes serialised | advisory xact lock `banking.player:<playerId>`, then the loan row `PESSIMISTIC_WRITE` (as shorten) | existing row |
| banking | `TakeMarketLoanService` (round 12 part 2, ADR 0042) | a market loan's checks (capacity over all banks, one unjudged forecast at a time, recent results, no default) against the rating in force | advisory xact lock `banking.player:<playerId>`, then the `credit_rating` row (below); the new loan and its `market_forecast` row are new (PK backstops; partial unique index `ux_market_forecast_pending (player_id) WHERE judged_at IS NULL`) | first insert |
| banking | `CreditRatingPersistenceAdapter.lockOrCreate` (`CreditRatingSpringDataRepository.insertIfAbsent` + `findByIdForUpdate`; round 12, ADR 0042) | one rating row per player; a score change and the market-loan checks serialised | `INSERT … ON CONFLICT (player_id) DO NOTHING`, then `PESSIMISTIC_WRITE`; taken after the player lock (market loan) or first (judging) | first insert / existing row |
| banking | `MarketForecastSpringDataRepository.findDueUnjudgedForUpdate`, `saveJudgement` (round 12, ADR 0042) | a forecast is judged exactly once; the score moves once | `PESSIMISTIC_WRITE` on the player's unjudged rows with `forecast_game_day <= gameDay`, **after** the `credit_rating` row (lock order: rating, then forecast; judging never takes the player lock or a loan row); backstop `UPDATE … WHERE judged_at IS NULL` (0 rows rolls the judging back) | existing row |
| banking | `StructuralProfitDaySpringDataRepository.insertIfAbsent` (round 12, ADR 0042) | one structural profit per player and game day (the first result kept) | `INSERT … ON CONFLICT (player_id, game_day) DO NOTHING`, in its own mini transaction with the inbox, before the judging mini transaction | unique index |
| operations | `GetForecastService` (round 12 part 2, ADR 0042) | none: the structural forecast is a read-only query | plain reads in one read-only transaction, no lock | n/a |
| home-view | `HomeStandingPersistenceAdapter.lockForProjection` (round 9, ADR 0031) | the standing block and its seven positions | advisory xact lock `home.standing:<playerId>`, as the other projections | the row may be absent |
| home-view | `HomeOperationsPersistenceAdapter` `home_result_day` rows (round 9, ADR 0031) | the seven-day strip | written under the existing `home.operations:<playerId>` lock | as above |
| all | `ProcessedEventStore.markProcessed` (libs/outbox) | consumer inbox | PK `(consumer, event_id)` | unique index |
| all | outbox relay claim (libs/outbox, ADR 0018) | outbox rows | `FOR UPDATE SKIP LOCKED` + lease and `lock_token` fencing; replaces the `outbox-relay:<producer>` advisory lock | queue/claim |
| libs/outbox | `OutboxRelayScheduler` `synchronized` lifecycle | local executor | Java monitor | not coordination; allowed exception |

Unlocked reads that are fine (pure reads, or pre-checks the locked path repeats): `GetFleetService`,
`GetRoutesService`, `GetHubsService`, `QuoteRouteService`, `AssignAircraftService` first check,
`RouteResolver` (the store re-reads under `FOR UPDATE`), `LogInService`, the jobs' id listings.

### DLT runbook (Kafka consumers)

A record lands in `<topic>.<consumer-group>.dlt` after 5 failed attempts (or at once if it can never
succeed). The DLT record keeps the original key, value and headers plus Spring's
`kafka_dlt-exception-*` headers.

1. Look: `docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server
   localhost:9092 --topic <topic>.<group>.dlt --from-beginning --formatter-property print.key=true
   --formatter-property print.headers=true`. Read `kafka_dlt-exception-fqcn` and `-message`.
2. Decide: a poison record (bad JSON, unknown version, invalid value) is a producer bug: fix the
   producer, do not replay. A transient cause (database down, lock or statement timeout, missing
   aggregate that now exists, e.g. a wallet created late) can be replayed.
3. Replay: re-publish the record unchanged (same key, value and headers) to the original topic, e.g.
   with `kafka-console-producer.sh --property parse.key=true --property parse.headers=true`. The
   consumer inbox (`processed_event`) makes a replay of an already applied event a no-op, so
   replaying is safe.
4. Payment requests whose debit was dead-lettered are also closed by the payment timeout jobs
   (cancel or expire after the timeout); a late debit then leads to an automatic refund.
5. Outbox rows that reached `DEAD` are re-queued with one SQL statement (ADR 0018):
   `UPDATE outbox_event SET status='PENDING', attempts=0, next_attempt_at=now(), dead_at=NULL WHERE id=…`.

## Consequences

- Any number of replicas can run every service: jobs take disjoint rows, the lease keeps scans
  from piling up, and no lock is held across network I/O.
- A request that waits more than 5 s on a lock fails fast with 503 instead of tying up a
  connection; a listener retries it with backoff.
- New code is checked at build time (ArchUnit and source scan) and at run time (adapter guard).
- A future outbound adapter must be marked `@RemoteCall` on its port and call
  `requireNoTransaction()` first; a future job must take a lease and claim with `SKIP LOCKED`.
