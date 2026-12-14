# READY: finance API (round 12 part 2, branch `feature/market-loans`)

The banking endpoints of brief M-d and their web provider states exist on `feature/market-loans`. The operations
forecast endpoint (`GET /api/operations/forecast`) and its three states follow after the merge of `feature/training`
(this file is updated then; its shape is the frozen one of M-d).

## Banking endpoints (player from the JWT)

| Method | Path | Result |
|---|---|---|
| `GET` | `/api/banking/rating` | `200 { rating, score, ratingFloor, nextRatingAt \| null, marketCapacity, marketOutstanding, pending: { loanId, forecastGameDay, forecast } \| null, judgements: [ { loanId, forecastGameDay, forecast, actual \| null, scoreChange, ratingAfter } ] }`. `rating` one of `C B BB BBB A AA AAA`; `forecastGameDay` an ISO date (`"2031-01-09"`); judgements newest first, at most 10 |
| `GET` | `/api/banking/market-quote?bankId=&principal=&termWeeks=` | `200 { bankId, principal, termWeeks, annualRateBp, ratingAdjustmentBp, charges, total, weeklyPayment, rating, forecastGameDay }`; errors `banking.bank_not_found` 404, `banking.invalid_term` 400, `banking.invalid_amount` 400, `banking.bank_locked` 409, `banking.defaulted` 409, `banking.market_capacity_exceeded` 409, `banking.no_results_yet` 409; a missing parameter `request.invalid` 400 |
| `POST` | `/api/banking/market-loans` `{ bankId, principal, termWeeks, forecast }` | `202 { loanId, status: "PENDING_DISBURSEMENT", principal, annualRateBp, charges, total, weeklyPayment, kind: "MARKET", forecast: { forecastGameDay, forecast, actual: null, scoreChange: null } }`; errors as the quote plus `banking.invalid_forecast` 400 (forecast missing, `null`, fractional, non-numeric or beyond ±10^12) and `banking.forecast_pending` 409 |
| `GET` | `/api/banking/loans`, `/api/banking/loans/{loanId}` | additive `kind` (`EXPRESS \| MARKET`) and `forecast` (`{ forecastGameDay, forecast, actual \| null, scoreChange \| null }`, `null` for an express loan) |
| `POST` | `/api/banking/loans` | the `202` body also gains `kind: "EXPRESS"` and `forecast: null` (additive) |

`banking.market_capacity_exceeded` ProblemDetail: `{ type, title, status: 409, detail, code, capacity, outstanding }`
(both integers). Every error body carries `code`.

## Web provider states (banking `WebHttpPactProviderTest`, exact strings)

`<P>` = `player 11111111-2222-4333-8444-555555555555 is logged in`.

| State | What it serves |
|---|---|
| `<P> and has a BB rating and no market loan` | rating `BB`, score 25, `ratingFloor` 20, `nextRatingAt` 30, capacity 500,000, outstanding 0, `pending` null, `judgements` []; the quote and the market loan priced by the real domain for **any** values sent (bank rate 1000 bp, today = game day 2031-01-01, so `forecastGameDay` = `2031-01-09`; `BB` adjustment +100 bp): an offered term and principal >= 10,000 give `200`/`202`; an unknown term `banking.invalid_term`; a principal below 10,000 `banking.invalid_amount`; a missing/`null`/fractional forecast `banking.invalid_forecast`; an unknown bank `banking.bank_not_found`; over 500,000 `banking.market_capacity_exceeded` |
| `<P> and has a market loan waiting for its forecast day` | rating with `pending` = `{ loanId: "0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e66", forecastGameDay: "2031-01-09", forecast: 250000 }`; `POST /market-loans` (any body with an offered term) `banking.forecast_pending` 409; `GET /loans` lists that loan (`ACTIVE`, `kind: "MARKET"`, `forecast` with `actual` and `scoreChange` null); `GET /loans/0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e66` the same loan in detail; the quote still answers |
| `<P> and has a judged market loan` | rating `BB` score 29 with one judgement (`forecast` 250000, `actual` 260000, `scoreChange` 4, `ratingAfter` `BB`), `pending` null; the loan's `forecast` judged (`actual` 260000, `scoreChange` 4) |
| `<P> and has a judged market loan without a result` | rating `B` score 15 with one judgement (`actual` null, `scoreChange` -10, `ratingAfter` `B`); the loan's `forecast` with `actual` null, `scoreChange` -10 |
| `<P> and has a C rating` | rating `C` score 5, capacity 0; quote and market loan (valid term, principal, forecast) `banking.market_capacity_exceeded` with `capacity` 0 and `outstanding` 0 |
| `<P> and has no results yet` | rating `BB`; quote and market loan (valid term, principal) `banking.no_results_yet` |
| `<P> and is refused a loan` (existing state, extended) | market quote and market loan: any bank but `MINIBANK` `banking.bank_locked`; `MINIBANK` `banking.defaulted` |

Fixed examples a consumer can rely on: bank `MINIBANK` (terms 4, 8, 12), principal `100000`, term `4`.

## Operations (after the merge of `feature/training`)

`GET /api/operations/forecast` → `{ gameDay | null, days: [ { gameDay, kind: "ACTUAL" | "ESTIMATE", turnover,
flightCosts, loanCharges, payroll, structuralProfit } ] }`; states `<P> and has a forecast`, `<P> and has a forecast
without yesterday's result`, `<P> and has no game day yet` (to be detailed in this file when they exist).

## Fleet (P12)

States `<P> and has a paid order`, `<P> and has a rejected order`, `<P> and has a timed-out order` in fleet's
`WebHttpPactProviderTest` (to be detailed in this file when they exist).
