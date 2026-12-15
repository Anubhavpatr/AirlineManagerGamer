# ADR 0042: Financial-markets loans, the credit rating and the structural forecast

- Status: accepted
- Date: 2026-12-15
- Builds on: [ADR 0027](0027-banking-context.md) (banking, express loans), [ADR 0036](0036-payroll-and-loan-extension.md)
  (payroll, extension), [ADR 0031](0031-operations-banking-home-progression-upstream.md) (structural profit, loan
  charges), [ADR 0038](0038-services.md) and [ADR 0041](0041-staff-training-and-managers.md) (what the day's
  characteristics are made of), [ADR 0018](0018-outbox-relay-mini-transactions.md) and
  [ADR 0019](0019-database-coordination-and-job-leases.md) (outbox, coordination), [ADR 0033](0033-pact-contract-testing.md)
  and [ADR 0034](0034-frontend-pacts-and-broker.md) (pacts).
- Contract: `docs/next/round-12-brief.md` PART 2 (M-a to M-e, frozen).
- Decision log: `docs/decisions/agent-marketloans.md`.

## Context

**(source)** A second loan type with its own capacity: the player forecasts the structural profit eight days ahead,
the forecast is judged against the actual figure; profit above the forecast is ignored, a shortfall lowers the rating
(a small one less than a big one), a forecast far too low is not rewarded, one loan rarely moves the rating. The rating
runs from C to AAA, is airline-wide, applies to every bank, and a better one means a lower rate. A forecast by column
for yesterday, today and tomorrow is indicative only.

**(ours)** The seven steps, the score, every band, capacity and rate adjustment, one unjudged forecast at a time, the
four forecast days and the structural columns only.

## Decision

### The credit rating (banking, `credit_rating`)

- Seven ratings `C B BB BBB A AA AAA`; a score 0..69, start 25 (`BB`), rating = `values()[floor(score / 10)]`;
  `ratingFloor = index × 10`, `nextRatingAt = (index + 1) × 10` (`null` at `AAA`).
- Capacity of market principal outstanding over all banks: 0, 250,000, 500,000, 1,000,000, 1,500,000, 2,500,000,
  4,000,000. Rate adjustment on the bank's rate for the term (round 8 rule): +200 (`C`, never applied: no capacity),
  +200, +100, 0, −50, −100, −150 bp, floored at 100 bp.
- `CreditRating` is an aggregate (one row per player, created on first use: insert-if-absent, then
  `PESSIMISTIC_WRITE`). It records no event (no new events this round).

### Judging (`ForecastJudgement`, integer basis points)

| case | base | band | change |
|---|---|---|---|
| met (`a >= f`), `gap = a − f` | `max(|a|, 10,000)` | `gap × 10,000 <= base × 1,000` | +4 |
| | | `gap × 10,000 <= base × 2,500` | +2 |
| | | else | 0 |
| shortfall (`a < f`), `gap = f − a` | `max(|f|, 10,000)` | `gap × 10,000 <= base × 500` | −2 |
| | | `gap × 10,000 <= base × 2,000` | −5 |
| | | else | −10 |
| no result for the day | | | −10, `actual` null |

The score is clamped to 0..69 after each judgement. Every judgement is stored on its forecast row (`actual`,
`score_change`, `judged_at`), so the history and each judgement's `ratingAfter` are replayed from 25 in judging
order; `credit_rating.score` always equals that replay.

### The market loan (banking)

- `POST /api/banking/market-loans { bankId, principal, termWeeks, forecast }`: a `Loan` with `kind = MARKET` and the
  adjusted rate, through the **same** disbursement saga, installments, repayments, shorten and extend, wallet
  reasons and `banking.loan.events.v1` events as an express loan (consumers see a loan). It is **not** checked against
  the bank's express maximum, and express loans no longer count market loans in that maximum (separate capacities).
- Refusals, in this order after the request's own checks (`bank_not_found`, `invalid_term`, `invalid_amount`,
  `invalid_forecast`): `bank_locked`, `defaulted`, `forecast_pending` (an unjudged forecast exists),
  `no_results_yet` (no structural profit in game days `today − 7 .. today`), `market_capacity_exceeded`
  (`outstanding + principal > capacity`; ProblemDetail with `capacity` and `outstanding`). `outstanding` is what the
  player still owes on market loans (`remaining`, as the express limit counts it).
- The forecast row (`market_forecast`, PK `loan_id`) is inserted with the new loan, its write-once columns being
  the loan, player, `forecast_game_day = today + 8` and `forecast`. A partial unique index
  (`player_id WHERE judged_at IS NULL`) backs "one at a time".

### One aggregate per transaction, two writers of a forecast row

The forecast row has two writers with disjoint columns: the new `Loan` inserts its immutable part, the
`CreditRating` judges it once. Taking a market loan writes one aggregate (the new loan; the rating row is only
read, under its lock); judging writes one aggregate (the rating and its forecasts' judgement columns). The loan
never writes the judgement columns; the rating never writes a loan.

### Lock order (ADR 0019 rows)

- Market loan: advisory xact lock `banking.player:<playerId>` → `credit_rating` row → new rows.
- Judging: `credit_rating` row → the player's unjudged forecast rows due by the day. Judging never takes the player
  lock or a loan row; taking a loan never locks a forecast row; express loans, answers and jobs take player → loan
  as before. No cycle.

### The results listener (banking ← operations)

`operations.DailyResultSettled` and `operations.DailyResultUnpaid` v1 on `operations.result.events.v1` (banking
reads `playerId`, `gameDay`, `structuralProfit`; other fields ignored; `playerId` and `gameDay` required, else the
DLT). Two mini transactions, one thing each (R4):

1. inbox + `structural_profit_day` insert-if-absent (`ON CONFLICT DO NOTHING`; an event without
   `structuralProfit` records nothing);
2. judging, **on every delivery** (also a duplicate): a plain read first (no lock when nothing is due), then the
   rating row, the due forecast rows, `actual` = the structural profit of the forecast's own day from the replica,
   or none (−10) when that day has no row, then `UPDATE … WHERE judged_at IS NULL`. A failure between the two is
   repaired by the retry; a forecast is never judged twice.

No remote call, no event, no wallet command in either.

### The structural forecast (operations, read-only)

`GET /api/operations/forecast` → four days: `today − 1` (`ACTUAL` from its daily result, else `ESTIMATE`), `today`,
`today + 1`, `today + 8`. Columns `turnover`, `flightCosts`, `loanCharges`, `payroll`, `structuralProfit =
turnover − flightCosts − loanCharges − payroll`. An estimate runs the settlement's own path: `DayCharacteristics.of`
(the segments overlapping the day, their markets and fares in force, the spending level, services and training
points in force that day as far as known today) and `DaySettlement.linesFor` with the day's effects (the route-day
rule), with today's `loan_charge` and `payroll_rate` replicas. New files only (`domain.forecast`,
`GetForecastQuery`, `GetForecastService`, `ForecastController`, `ForecastResponse`); no lock, no migration. Before
the game world starts: `gameDay` null, no days.

### Contracts

- Banking `V2__market_loans_and_rating.sql`: `loan.kind` (`EXPRESS` default), `market_forecast`, `credit_rating`,
  `structural_profit_day`.
- HTTP (brief M-d): `GET /api/banking/rating`, `GET /api/banking/market-quote`, `POST /api/banking/market-loans`,
  additive `kind` and `forecast` on the loan bodies (also the express `202`), `GET /api/operations/forecast`.
- Pacts: banking ← operations `operations.DailyResultSettled v1: structural profit` and
  `operations.DailyResultUnpaid v1: structural profit` (consumer `OperationsEventsPactTest` in banking; provider
  methods in operations' `OperationsMessagePactProviderTest`). Web provider states with the frozen strings in
  banking, operations and fleet (P12) `WebHttpPactProviderTest`; the quote and the market loan answer from the real
  domain for whatever values the frontend sends.

## Consequences

- A player can borrow beyond the express maximum of their banks, bounded by the rating; a bad forecast costs rate
  and capacity on the next market loans, never on express loans.
- The rating moves slowly (+4 at best, −10 at worst per loan, one loan at a time, a forecast eight days out), as the
  source describes.
- A forecast whose day never produces a result (no settlement that day) is judged as missing once any later day
  arrives; a player without any later result keeps the forecast pending (and cannot take another market loan).
- The forecast is indicative: a fare, schedule or setting changed after the estimate changes the actual day.
