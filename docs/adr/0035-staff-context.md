# ADR 0035: Staff context (jobs, agency and permanent staff, hiring, daily payroll)

- Status: accepted
- Date: 2026-12-14
- Builds on: [ADR 0001](0001-pessimistic-locking.md) (pessimistic locking),
  [ADR 0006](0006-wallet-credit-debit.md) (wallet commands),
  [ADR 0018](0018-outbox-relay-mini-transactions.md) and
  [ADR 0019](0019-database-coordination-and-job-leases.md) (job leases, `SKIP LOCKED` claims),
  [ADR 0033](0033-pact-contract-testing.md) (message pacts).
- Contract: `docs/next/round-10-brief.md` Part 2, section A (frozen).
- Decision log: `docs/decisions/agent-staff.md` (D1 to D11).

Every rule is marked **(source)** when the source game describes it and **(ours)** when it is our
design.

## Context

**(source)** Every hub, route and aircraft brings in work. Agency (temporary) workers fill it at first
and are expensive; the player hires them permanently for a one-off cost and then pays a lower daily wage.
Idle permanent staff can be let go. Payroll is a daily cost that the structural profit subtracts.

Nothing in the game models staff yet. Network and fleet already publish every asset change
(`HubOpened`, `RouteOpened`, `RouteClosed`, `AircraftDelivered`, `AircraftSold`), and the wallet takes
money requests from any context (ADR 0006).

## Decision

A new service `staff-service` (package `com.airlinemanager.staff`, port 8092, schema `staff`, gateway
`/api/staff/**`, topic `staff.workforce.events.v1` keyed by `playerId`), wired like progression-service.

### Jobs, agency and idle workers

- **(ours)** Jobs per asset: hub 25; route `6 + floor(distanceKm / 1,500)`; aircraft
  `3 + ceil(cabinUnits / 30)` with `cabinUnits = economy + 2 × business + 3 × first`.
- **(source)** Agency workers fill the jobs permanent staff do not: `agency = max(0, jobs − permanent)`;
  `idle = max(0, permanent − jobs)` (idle staff are still paid).
- **(ours)** Wages per worker and game day: agency 120, permanent 60; hiring cost 300 per worker, once
  (`app.staff.wages.*`). `dailyPayroll = agency × 120 + permanent × 60`.
- The `staffed_asset` replica (`PK (kind, asset_id)`) keeps each asset's jobs; a removal before its open
  stores a tombstone so a late open is ignored (D5). The replica row and the workforce change in one
  transaction (D4).

### Aggregates

- `Workforce` (one per player, created by the first asset): jobs per kind, permanent staff, the wages the
  payroll was computed with (configured wages apply at the next change, D6) and its hiring requests
  (children, D1). Every change of jobs, permanent staff or pay records `staff.WorkforceChanged` v1.
- `PayrollCursor` (one per player, created with the workforce) with its `payroll_day` rows
  (`PK (player_id, game_day)`).

### Hiring (a wallet saga)

`POST /api/staff/hiring { workers }` → at most one `PAYMENT_PENDING` hiring per player (partial unique
index) → `wallet.DebitRequested` `staff.hiring` for `workers × 300`. `WalletDebited` → permanent +=
`min(workers, agency now)` and the cost of any excess is refunded with `wallet.CreditRequested`
`staff.refund` (D3, the jobs may have shrunk meanwhile); `WalletDebitRejected` → `REJECTED`. A debit
unanswered for `app.staff.payment-timeout` (2 min, real time) is `TIMED_OUT` by the `staff.hiring-timeout`
job; a debit that still arrives is refunded once. Request ids: hiring random (the id the player polls),
refund UUID v5 of `staff.refund:<requestId>` (D10).

### Retirement

`POST /api/staff/retirement { workers }`: **(ours)** free and immediate, idle permanent staff only.

### Payroll

Job `staff.payroll` (lease, `app.staff.payroll-interval`, 30 s; CI 5 s): claims `payroll_cursor` rows
behind the last complete game day `FOR UPDATE SKIP LOCKED LIMIT 25` (keyset by player id), then one mini
transaction per player and day: re-lock the cursor `SKIP LOCKED`, domain re-check, `amount =
dailyPayroll + carriedUnpaid`, insert the `payroll_day` (the primary key is the backstop) and
`wallet.DebitRequested` `staff.payroll` (request id UUID v5 of `staff.payroll:<playerId>:<gameDay>`).
At most one older day is caught up; older days are skipped and logged. A zero amount advances the cursor
without a debit (D9). `WalletDebitRejected` carries the amount into the next day's request; **(ours)**
nothing else happens in round 10 (no strike, no penalty). There is no payroll timeout: the wallet always
answers (D8).

### HTTP API

As frozen in the brief and listed in `docs/decisions/READY-staff-api.md`: `GET /api/staff`,
`POST /api/staff/hiring` (202), `GET /api/staff/hiring/{requestId}`, `POST /api/staff/retirement`;
errors `staff.invalid_workers` 400, `staff.not_enough_agency_workers` 409, `staff.hiring_pending` 409,
`staff.hiring_not_found` 404, `staff.not_enough_idle_workers` 409.

### Locks (ADR 0019)

| Site | Lock order |
|---|---|
| asset event | inbox PK → workforce row `PESSIMISTIC_WRITE` (absent: advisory xact `staff.workforce:<playerId>`, re-read, insert) → `staffed_asset` insert-if-absent, else row `PESSIMISTIC_WRITE` → `payroll_cursor` insert-if-absent |
| hire, retire | workforce row `PESSIMISTIC_WRITE` |
| wallet answer | inbox PK → workforce row (hiring) or cursor row (payroll) `PESSIMISTIC_WRITE`; the owner is found by a scalar read of the request id first |
| hiring timeout job | lease `staff.hiring-timeout` → workforces with an overdue hiring `FOR UPDATE OF w SKIP LOCKED LIMIT 25` |
| payroll job | lease `staff.payroll` → cursor claim `SKIP LOCKED LIMIT 25` → per player cursor `SKIP LOCKED` → `payroll_day` insert; the workforce's payroll is a plain read |
| game clock | inbox PK → advisory xact `staff.game_clock:main` |

## Consequences

- Operations replicates `WorkforceChanged` and subtracts the payroll in the structural profit
  ([ADR 0036](0036-payroll-and-loan-extension.md)); the wallet files `staff.hiring` and `staff.payroll`
  under a new cash-flow category `staff`.
- Message pacts: staff ← network, fleet, world, wallet; wallet ← staff; operations ← staff.
- Deferred: training (five areas, characteristic bonuses), managers, staff research, the distribution of
  workers per hub and route on screen, and any penalty for unpaid payroll.
