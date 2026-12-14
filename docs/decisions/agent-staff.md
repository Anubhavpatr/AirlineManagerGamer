# Agent staff: decision log (round 10, Part 2)

Branch `feature/staff`. Brief: `docs/next/round-10-brief.md` Part 2 (A, B1 to B4). Standing rule: no questions;
every (Recommended) option taken; every decision logged here.

## Plan

### Staff context (`services/staff-service`, package `com.airlinemanager.staff`, port 8092, schema `staff`)

**Aggregates**

| Aggregate | Table(s) | Notes |
|---|---|---|
| `Workforce(playerId)` | `workforce`, `hiring_request` | jobs per asset kind (hub, route, aircraft), `permanent`, the wages it was last computed with, the stored `dailyPayroll`, the player's hiring requests (children, like a loan's installments). Agency and idle are derived. |
| `PayrollCursor(playerId)` | `payroll_cursor`, `payroll_day` | `lastPaidGameDay`, `carriedUnpaid`, one `payroll_day` row per paid day (request id, amount, status). |
| (replica, not an aggregate) `StaffedAsset` | `staffed_asset` | `(kind, asset_id)` PK, `jobs`, `removed` (tombstone). |
| (cache) `GameClock` | `game_clock` | from `world.GameWorldStarted`, same rules as progression/banking. |

**Jobs per asset (brief A).** Hub 25; route `6 + floorDiv(distanceKm, 1500)`; aircraft
`3 + ceilDiv(economy + 2 × business + 3 × first, 30)`. `JobRules` in the domain.

**Workforce rules.** `jobs = hubJobs + routeJobs + aircraftJobs`; `agency = max(0, jobs − permanent)`;
`idle = max(0, permanent − jobs)`; `dailyPayroll = agency × agencyWage + permanent × permanentWage`. Wages
from `app.staff.wages.{agency-per-day, permanent-per-day, hiring-cost}` (120, 60, 300). Every change of
`jobs`, `permanent` or the wages (the configured wages are applied at each change) records
`WorkforceChanged`.

**Hiring saga** (as banking's loan payments). `requestHiring(workers)`: `workers >= 1`
(`staff.invalid_workers`), no pending hiring (`staff.hiring_pending`), `workers <= agency`
(`staff.not_enough_agency_workers`); new `HiringRequest(PAYMENT_PENDING, cost = workers × hiringCost)`,
`HiringPaymentRequested` → `wallet.DebitRequested staff.hiring`. Answers:
- `WalletDebited` on `PAYMENT_PENDING`: `HIRED`, `hired = min(workers, agency now)`; the excess
  `(workers − hired) × (cost / workers)` is refunded (`staff.refund`, deterministic request id); `permanent +=
  hired` → `WorkforceChanged`.
- `WalletDebitRejected` on `PAYMENT_PENDING`: `REJECTED`, nothing else.
- `WalletDebited` on `TIMED_OUT` (late debit): the whole cost refunded once (`staff.refund`).
- anything else (repeat, credit of a refund): no change.
- Timeout: `PAYMENT_PENDING` older than `app.staff.payment-timeout` (2 min real time, banking's value) →
  `TIMED_OUT`, by job `staff.hiring-timeout` (`app.staff.payment-timeout-interval` PT15S, banking's).

**Retirement.** `retire(workers)`: `workers >= 1` (`staff.invalid_workers`), `workers <= idle`
(`staff.not_enough_idle_workers`); free and immediate; `permanent -= workers` → `WorkforceChanged`.

**Daily payroll.** Job `staff.payroll` (lease, `app.staff.payroll-interval` PT30S): (1) claim transaction:
cursors behind the last complete game day, keyset by player id, `FOR UPDATE SKIP LOCKED LIMIT 25`, returns
ids; (2) per player one mini transaction: cursor `FOR UPDATE SKIP LOCKED` (busy → skipped), domain re-check
`PayrollCursor.nextDay` (like `RankingCursor`: the due day, at most one older day caught up, older days
skipped and logged), plain read of the stored `workforce.daily_payroll`, `amount = dailyPayroll +
carriedUnpaid`; `amount > 0` → `payroll_day` row (PK `(player_id, game_day)`: backstop) and
`wallet.DebitRequested staff.payroll` (deterministic request id from player and day); `carriedUnpaid = 0`;
cursor advanced. `WalletDebited` → day `PAID`; `WalletDebitRejected` → day `REJECTED` and
`carriedUnpaid += amount`. No payroll timeout (ours, D8).

**Cursor creation.** In the transaction that creates the workforce (first asset event):
`payroll_cursor` `INSERT … ON CONFLICT DO NOTHING` with `last_paid_game_day = today − 1` (game clock), or
`NULL` when the clock is unknown (then the first day paid is the last complete day).

### Lock orders (R4) and the ADR 0019 rows

| Site | Lock order |
|---|---|
| asset event (hub/route/aircraft open or remove) | inbox PK → workforce row `PESSIMISTIC_WRITE` (absent: advisory xact `staff.workforce:<playerId>`, re-read, insert) → `staffed_asset` (`INSERT … ON CONFLICT DO NOTHING`, else row `PESSIMISTIC_WRITE`) → `payroll_cursor` insert-if-absent (first time only) |
| hire / retire (HTTP) | workforce row `PESSIMISTIC_WRITE` (absent: nothing to change, the domain refuses) |
| wallet answer, hiring | inbox PK → workforce row `PESSIMISTIC_WRITE` |
| wallet answer, payroll | inbox PK → payroll cursor row `PESSIMISTIC_WRITE` |
| hiring timeout job | lease `staff.hiring-timeout` → workforce rows with an overdue hiring `FOR UPDATE OF w SKIP LOCKED LIMIT 25` |
| payroll job | lease `staff.payroll` → claim `payroll_cursor` `FOR UPDATE SKIP LOCKED LIMIT 25` (ids only) → per player: cursor `FOR UPDATE SKIP LOCKED` → `payroll_day` insert (PK backstop); workforce read without lock |
| game clock | inbox PK → advisory xact `staff.game_clock` |
| operations payroll rate | inbox PK → `payroll_rate` `INSERT … ON CONFLICT DO NOTHING`, else row `PESSIMISTIC_WRITE` |
| banking extend | advisory xact `banking.player:<playerId>` → loan row `PESSIMISTIC_WRITE` (as shorten) |

### Upstream

- **Operations (B1, `V5__payroll.sql`)**: `payroll_rate(player_id PK, daily_payroll, changed_at)`, newer
  `changedAt` wins; `daily_result.payroll BIGINT NOT NULL DEFAULT 0`. Settlement reads the rate (plain read,
  like the loan charges); `structuralProfit = revenue − costs − loanCharges − payroll`; both result events
  and `GET /api/operations/results` gain `payroll`.
- **Banking (B2)**: `Loan.extend(weeks, longestTerm, now)`; `extra = ceil(remaining × annualRateBp × weeks /
  (52 × 10,000))` added to `charges`, `total`, `remaining`; `weeksLeft += weeks`; `weeklyPayment =
  ceil(remaining / weeksLeft)`; `LoanTermsChanged(EXTEND)` always (remaining changed). Longest term =
  the bank's last (largest) offered term.
- **Wallet (B3)**: `CashFlowCategory.STAFF("staff")` before `OTHER`; `staff.hiring`, `staff.payroll` →
  `STAFF`; `staff.refund` → `REFUNDS` by the suffix rule.

## Decisions

- **D1 hiring requests are children of `Workforce`, not their own aggregate.** The debit answer changes the
  request (`HIRED`) and `permanent` in one transaction; with two aggregates that would break "one aggregate per
  transaction". Same shape as banking's loan with installments/repayments. Table `hiring_request`, a partial
  unique index enforces one `PAYMENT_PENDING` per player (backstop of `staff.hiring_pending`).
- **D2 `byAsset` carries jobs per asset kind** (`hubs`, `routes`, `aircraft` = jobs from hubs, routes,
  aircraft), not asset counts: the UI shows "jobs by asset kind" (Part 3).
- **D3 cap at jobs.** On `WalletDebited`, hired = `min(workers, agency now)`; the refund is the per-worker
  cost of the excess, so "permanent never passes jobs through a hire". Already idle staff are not touched.
- **D4 the staffed_asset replica and the workforce change in one transaction** (the replica row is the
  idempotency guard of the delta; operations' settlement does the same with its result row). The cursor
  insert at workforce creation is part of that transaction too (brief: "cursor row created with the
  workforce").
- **D5 removal before open** (cross-topic reordering is impossible per asset since each asset's events share
  a topic, but a replay could): a removal of an unknown asset inserts a tombstone (`removed = true`, jobs
  as known: 0) so a late open is ignored; the workforce is not created by a removal alone.
- **D6 wage changes.** The workforce stores the wages it was computed with; the configured wages are applied
  at the next change (asset, hire, retire). A config change alone publishes nothing until then (ours; no job
  rescans every workforce in round 10).
- **D7 `workers` null or below 1 → `staff.invalid_workers` 400** (the request body has no `@NotNull`, the
  domain decides, so the code is the brief's and not `request.invalid`). Check order for hiring: invalid,
  pending, not enough agency workers.
- **D8 no payroll timeout.** The wallet always answers a debit; a lost answer leaves one `payroll_day`
  `PENDING`, which costs the player nothing. Logged as "not in round 10".
- **D9 payroll amount zero** (no workforce cost and nothing carried): the cursor advances, no `payroll_day`
  row, no wallet request.
- **D10 hiring request id** is random (it is the id the player polls); refund ids are
  `nameUUIDFromBytes("staff.refund:<requestId>")`; payroll ids `nameUUIDFromBytes("staff.payroll:<playerId>:<day>")`.
- **D11 `LoanTermsChanged(EXTEND)` is recorded on every extension** (not only when the weekly payment
  changes, as for SHORTEN/REPAYMENT): remaining and weeks left always change.
- **D12 extension reads the bank plainly** (`BankCatalogue.findById`, reference data, no lock): banks are
  seeded and never change at run time; a missing bank of an existing loan is a programming error
  (`IllegalStateException`, 500), not a domain error.
- **D13 payroll in the result events: old-arity constructors kept.** `DailyResultSettled` and
  `DailyResultUnpaid` gain a trailing `long payroll`; the previous constructors delegate with 0, so existing
  callers and tests are unchanged. Additive v1 (brief's versioning choice, ADR 0036).
- **D14 wallet `CashFlowIntegrationTest` edited (deviation, a file I did not create).** Adding the `staff`
  category grows `byCategory` from 9 to 10 entries in the summary; the integration test's `hasSize(9)` was
  updated to 10 so CI stays green; likewise the unit tests `CashFlowControllerTest` (length 10, `staff` at
  index 8, `other` at 9) and `CashFlowSummaryTest` (a zero `STAFF` total before `OTHER`). No existing test
  changed its meaning.
- **D15 pact expectations.** Consumer tests assert the replica facts the listeners hand to the ports (jobs
  per asset computed from the example payloads: route 5,837 km → 9, aircraft 150/20/0 → 10); the upstream
  providers already had `@PactVerifyProvider` methods for every description used, so no provider code
  changed. Generated JSON is CRLF on this machine; git normalises it (no content diff on regeneration).
