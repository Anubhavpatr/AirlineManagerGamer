# DONE: round 12 part 2 (finance agent, `feature/market-loans`)

Contract: `docs/next/round-12-brief.md` PART 2 (M-a to M-e). Design: [ADR 0042](../adr/0042-market-loans-rating-and-forecast.md).
Decision log: [agent-marketloans.md](agent-marketloans.md). API for the frontend: [READY-finance-api.md](READY-finance-api.md).
Not pushed.

## Built

- **Banking** (`V2__market_loans_and_rating.sql`): `loan.kind`, `market_forecast`, `credit_rating`,
  `structural_profit_day`. Domain: `Rating`, `MarketRules`, `ForecastJudgement`, `MarketForecast`, `CreditRating`,
  `MarketStanding`, `MarketQuote`, `Loan.takeMarket`, refusals `forecast_pending`, `no_results_yet`,
  `invalid_forecast`, `market_capacity_exceeded`. Use cases: take a market loan (player lock → rating row), quote,
  rating view with history, record structural profit (inbox + insert-if-absent), judge forecasts (rating row →
  forecast rows, judged once). Endpoints `GET /api/banking/rating`, `GET /api/banking/market-quote`,
  `POST /api/banking/market-loans`; additive `kind` and `forecast` on the loan bodies. Listener
  `OperationsEventsListener` on `operations.result.events.v1` with its DLT.
- **Operations**: read-only structural forecast, `GET /api/operations/forecast` (new files in `domain.forecast`,
  `GetForecastQuery`, `GetForecastService`, `ForecastController`, `ForecastResponse`; one bean block in
  `UseCaseConfig`). No lock, no migration.
- **Merged** `feature/training` before the forecast (no conflicts), so estimates include the training points `T[c]`.
- **Docs**: ADR 0042; ARCHITECTURE.md section 3 (banking row, Operations → Banking relation, glossary: Market loan,
  Credit rating, Forecast judgement, Structural forecast) and section 7 (banking consumer row); ADR 0019 rows; feature
  inventory rows 40 and 41.

## Tests

- Banking unit tests: `ForecastJudgementTest`, `CreditRatingTest`, `MarketLoanTest`; application tests with fakes in
  `MarketLoanServicesTest` (lock order, refusals and their order, judging once, missing result −10, history replay);
  `MarketLoansControllerTest` (shapes and ProblemDetails); `ListenersTest` (three operations listener cases).
- Operations: `ForecastDayTest`, `ForecastUseCasesTest` (the harness: today's estimate equals the settled day,
  yesterday turns `ACTUAL`, the replicas' charges and payroll, no game day), `ForecastControllerTest`.
- Testcontainers (written, **not run locally**, CI runs them): `MarketLoansIntegrationTest` (V2 applied over V1
  rows, market loan end to end with the wallet saga, `forecast_pending`, judged +4 to 29, capacity 409, concurrent
  deliveries judge once).

## Pact pairs

| Consumer ← provider | Interactions | Where |
|---|---|---|
| banking ← operations | `operations.DailyResultSettled v1: structural profit`, `operations.DailyResultUnpaid v1: structural profit` | consumer `banking …contract.pact.OperationsEventsPactTest` → `contracts/pacts/banking-service-operations-service.json`; provider methods in operations `OperationsMessagePactProviderTest` (round 12 part 2 block), verified |
| web ← banking (states only) | `… and has a BB rating and no market loan`, `… has a market loan waiting for its forecast day`, `… has a judged market loan`, `… has a judged market loan without a result`, `… has a C rating`, `… has no results yet`; existing `… is refused a loan` extended (`bank_locked`, `defaulted`) | banking `WebHttpPactProviderTest` |
| web ← operations (states only) | `… and has a forecast`, `… has a forecast without yesterday's result`, `… has no game day yet` | operations `WebHttpPactProviderTest` (round 12 part 2 block) |
| web ← fleet (states only, P12) | `… and has a paid order`, `… has a rejected order`, `… has a timed-out order` | fleet `WebHttpPactProviderTest` |

The web interactions themselves are the frontend agent's (`contracts/pacts/web-*.json` not touched here).

## Checks run

- `./gradlew :services:banking-service:build :services:operations-service:build :services:fleet-service:build`:
  BUILD SUCCESSFUL (unit, web slices, ArchUnit, coordination rules, pact provider verification).
- `./gradlew pactConsumerTests` twice: both successful; the second changed no pact content (files that differed
  only in line endings were restored).

## Needs CI

- `./gradlew integrationTest` (Testcontainers; Docker not run here), in particular `MarketLoansIntegrationTest`.
- The web provider states against the frontend agent's regenerated `web-*.json` once its branch is merged.

## Deviations (with reasons; all in the decision log)

1. **Judging is not limited to `forecast_game_day == gameDay`**: every unjudged forecast due by the event's day is
   judged, with the forecast day's own result if banking has it, else −10. Results can arrive out of order and a day
   may never settle; the strict rule would leave a forecast (and the player's market borrowing) pending forever.
2. **Express maximum counts only express loans** and a market loan skips it: the brief's "separate capacity", applied
   both ways.
3. **Extra partial unique index** on the unjudged forecast per player: a database backstop for "one at a time".
4. **Shared state string** `… and has no game day yet` in operations: kept the frozen string in our own method; Pact
   JVM runs every method of a state, so the characteristics stub of round 9 and ours both apply.
5. **`ACTUAL` read through the existing `findLatest(player, 2)`** to keep "new files only" in operations.
