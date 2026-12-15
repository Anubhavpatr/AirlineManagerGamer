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

Every question answered "yes" / the (Recommended) option, per the standing rules.

1. **Forecast row, two writers, disjoint columns.** The new `Loan` inserts `market_forecast`'s write-once columns;
   the `CreditRating` writes only `actual`, `score_change`, `judged_at` (`UPDATE … WHERE judged_at IS NULL`).
   One aggregate written per transaction holds. (ADR 0042.)
2. **Lock orders.** Market loan: player advisory lock → `credit_rating` row. Judging: `credit_rating` row → due
   forecast rows; never the player lock or a loan row. No cycle with the express paths (player → loan).
3. **Judging reads the forecast day's own result.** The brief says judge when `forecast_game_day == gameDay`; we
   judge every unjudged forecast with `forecast_game_day <= gameDay` using the `structural_profit_day` row of the
   forecast's own day if it exists (it may arrive out of order), else as missing (−10, `actual` null). A forecast
   whose day never settles therefore cannot block market loans forever.
4. **Absent `structuralProfit`** in a result event: nothing recorded, the judging mini transaction still runs.
5. **Results window** for `no_results_yet`: game days `today − 7 .. today` inclusive.
6. **Market outstanding = `remaining`** of the player's market loans (charges included), the same measure the
   express limit uses. Express limit counts only `EXPRESS` loans; market loans skip the bank's express maximum.
7. **`C` adjustment (+200 bp)** kept in the table but never applied (capacity 0 refuses first).
8. **Check order.** Quote: term/amount → `bank_locked` → `defaulted` → `no_results_yet` → capacity. Take:
   term/amount → `invalid_forecast` → `bank_locked` → `defaulted` → `forecast_pending` → `no_results_yet` →
   capacity. Request checks run before any lock.
9. **`forecast` parsed as JSON node**: missing, null, fractional, text or out of ±10^12 → `banking.invalid_forecast`.
10. **Extra partial unique index** `ux_market_forecast_pending (player_id) WHERE judged_at IS NULL` backs "one
    unjudged forecast at a time" under the player lock.
11. **`score_change` stores the band's raw change**; `ratingAfter` in the history is the replay from 25 with the
    clamp, so it always matches `credit_rating.score`.
12. **GET rating / market-quote never create a rating row** (read-only; an absent row reads as score 25).
13. **Separate `MarketLoansController`** rather than growing `BankingController`.
14. **Pact state "… and has no game day yet"** already exists in operations (characteristics); our forecast
    method uses the same string in its own block. Verified in pact-jvm 4.7.7 that every `@State` method matching a
    name runs, so both stubs apply.
15. **Forecast `ACTUAL`** uses `DailyResults.findLatest(player, 2)` filtered on `today − 1`, so the existing port
    is unchanged (new files only in operations).
16. **Forecast estimates use today's replicas** of loan charges and payroll for every day (indicative).
17. **Merge of `feature/training`**: no conflicts; both blocks kept in `UseCaseConfig` and `WebHttpPactProviderTest`.
18. **ADR 0041 link** in ADR 0042 points to the training agent's ADR (on its branch; resolves after the merge).
