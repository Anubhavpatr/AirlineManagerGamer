# Decision log: Agent 2 (round 12 finance: market loans, the credit rating, the structural forecast; branch `feature/market-loans`)

The project owner pre-approved every option marked "(Recommended)" and asked for no questions: each
decision below lists the question, what was chosen and why. The contract is
[`docs/next/round-12-brief.md`](../next/round-12-brief.md) part 2 (M-a to M-e); the binding design is
[ADR 0042](../adr/0042-market-loans-rating-and-forecast.md).

## Plan

### Banking (`services/banking-service`, migration `V2__market_loans_and_rating.sql`)

1. **Aggregates.**
   - `Loan` (unchanged root) gains `kind` (`EXPRESS` | `MARKET`). A market loan is created by
     `Loan.takeMarket(...)` with the rating-adjusted quote and its **forecast**: the `market_forecast`
     row is inserted together with the new loan row (both new, no lock: the row is the loan's
     write-once child at creation). The loan aggregate carries the forecast read-only afterwards
     (`Loan.forecast()`), so `GET /loans` can show it; `LoanRepository.save` never writes it.
   - `CreditRating` (new root, row `credit_rating`, one per player, score 0..69, start 25). Its
     judging writes the **judgement columns** of the player's `market_forecast` rows (`actual`,
     `score_change`, `judged_at`), each exactly once. So the forecast row has two writers with
     disjoint columns: the loan inserts the immutable part, the rating judges it. One aggregate per
     transaction holds: taking a market loan writes a new loan (and reads the rating row under its
     lock); judging writes the rating and its forecast judgements.
   - `structural_profit_day`: a replica (insert-if-absent), not an aggregate.
2. **Lock order** (Javadoc of every multi-lock class):
   - taking a market loan: player advisory xact lock `banking.player:<playerId>` → the
     `credit_rating` row (insert-if-absent `ON CONFLICT DO NOTHING`, then `PESSIMISTIC_WRITE`) →
     inserts of the new loan and its forecast row (new rows, no lock).
   - judging: the `credit_rating` row (insert-if-absent, then `PESSIMISTIC_WRITE`) → the player's
     unjudged forecast rows with `forecast_game_day <= gameDay` (`PESSIMISTIC_WRITE`, ordered by loan
     id). Judging never takes the player lock or a loan row; taking a loan never locks a forecast row;
     so no cycle.
   - express loans, installments, wallet answers, shorten and extend: unchanged (player → loan row).
3. **The listener** of `operations.result.events.v1` (`DailyResultSettled`, `DailyResultUnpaid` v1)
   runs two mini transactions, one thing each (R4):
   1. inbox + `structural_profit_day` insert-if-absent (`ON CONFLICT DO NOTHING`, PK backstop);
   2. judging (always, also on a redelivery: judging is idempotent, so a crash between 1 and 2 is
      repaired by the retry).
   No remote call in either (R2); no event is published (the rating has no event this round).
4. **ADR 0019 rows:** `CreditRatingPersistenceAdapter.lockOrCreate` (insert-if-absent + row lock),
   `MarketForecastSpringDataRepository.findDueUnjudgedForUpdate` (row lock, after the rating row),
   the `UPDATE … WHERE judged_at IS NULL` backstop, `StructuralProfitSpringDataRepository.insertIfAbsent`
   (PK), `TakeMarketLoanService` (player lock → rating row).
5. **Order of work:** V2 → rating domain with unit tests → market loan domain → use cases with fakes →
   adapters → web → READY-finance-api.md → merge `feature/training` → operations forecast → pacts →
   docs → tests and checks → DONE.

### Operations (`services/operations-service`, forecast only, no migration)

6. `GET /api/operations/forecast` built from new files only (`domain/forecast/*`, `GetForecastQuery`,
   `GetForecastService`, `ForecastController`, `ForecastResponse`), read-only, no lock; it reuses
   `RouteDayCalculator` and `DayCharacteristics` as merged from `feature/training`.

## Decisions

(Appended as the work goes.)
