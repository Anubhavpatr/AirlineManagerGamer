# ADR 0043: Frontend training, managers, market loans, the rating and the structural forecast

- Status: accepted
- Date: 2026-12-15
- Builds on: ADR 0010 (polling rule), ADR 0013 / 0022 (frontend fleet), ADR 0024 / 0032 (frontend
  operations and characteristics), ADR 0034 (frontend pacts, consumer `web`), ADR 0037 (the staff slice),
  ADR 0040 (services, orders, the round 11 frontend). The round 12 brief (`docs/next/round-12-brief.md`:
  "Rules for all new code", Part 1 T-b..T-g and the T-h web rows, Part 2 M-a, M-d and the M-e web rows,
  Part 3). Backend: ADR 0041 (staff training and managers, training agent) and ADR 0042 (market loans,
  the rating and the forecast, finance agent), written in parallel.
- Decision log: `docs/decisions/agent-trainingui.md`.

## Purpose

Round 12 lets the player train permanent staff by area (entry level, professional, manager), turns
trained headcounts into characteristic points through gauges, makes managers lower the payroll, and adds
financial-markets loans whose rate depends on a C to AAA credit rating judged on the player's own
forecast of the structural profit eight game days ahead. The web app shows all of it on the existing
`/staff` and `/bank` pages and the characteristics panel. It was built against the frozen tables of the
brief while staff, operations and banking changed; every call is mocked in the unit tests and pinned in
the `web` pacts on the frozen provider states.

## Decisions

1. **No new slice.** Training and managers live in `features/staff` (`model/training.ts`,
   `model/useTraining.ts`, `ui/TrainingAreas.tsx`, `ui/TrainForm.tsx`, `ui/ManagersPanel.tsx`); the rating
   and market loans in `features/banking` (`model/rating.ts`, `useRating`, `useMarketQuote`,
   `ui/RatingCard.tsx`, `ui/MarketLoanForm.tsx`); the forecast in `features/operations`
   (`getForecast`, `forecastKeys`, `model/forecast.ts`, `useForecast`, `ui/ForecastTable.tsx`), shown on
   `/bank`. No new route.
2. **Parsing is tolerant where the brief is additive.** `levels`, `training`, `managers` and the new wages
   of `GET /api/staff` are `.optional()`: against an older backend the page shows no Training or Managers
   section. `training.pending` and a training's `trained` are nullable; the characteristics' `training`
   block is read like `services` (partial, nullable, optional). The loans' `kind` and `forecast` are
   `.nullable().optional()`; a loan without `kind` is shown as an express loan. Rating, quote and
   forecast bodies are new endpoints and parsed strictly (the rating an enum of the seven values).
   Banking's game days (`forecastGameDay`) are read as text, an ISO date or a number.
3. **Training is a second saga on the staff page, with its own hook.** `useTraining` posts, follows the
   202 with `usePollUntilSettled` on `GET /api/staff/training/{id}` (key `staffKeys.training.poll`)
   until `TRAINED`, `REJECTED` or `TIMED_OUT`, and also follows a `training.pending` found on load. On a
   settled read it invalidates the staff read model, the wallet and Home; `TRAINED` also invalidates the
   operations characteristics (the training points). The form is locked while a training is pending;
   "still processing" with "Check again" after the poll's timeout, as for hiring.
4. **Rules are plain tested functions.** Eligible workers per step (recruits for `ENTRY`, the area's
   entry workers for `PROFESSIONAL`, its professionals for `MANAGER`), the cost preview `workers ×
   wages.trainingCost[step]`, the draft check (1..eligible, at most 1,000), gauge progress (`units` is the
   whole fill: the bar shows `units mod size` and the count of full gauges), coverage text, the
   over-ratio warning, words per training status (TRAINED shows `trained`, and the refunded rest when
   capped); rating and judgement words, the score bar from `ratingFloor` to `nextRatingAt`, capacity
   left, forecast parsing (negative allowed), the market-loan draft check (the market capacity, not the
   bank's express maximum), the loan's forecast in words; forecast day labels and the prefill estimate.
5. **The market-loan form is its own form with a bank select**, not a mode of the express form: the
   limits differ (market capacity, not `availableToBorrow`) and it carries the forecast. The quote is
   asked for bank, amount and term only (debounced, `bankingKeys.marketQuote`). The forecast field is
   **prefilled with the structural profit of the judging day**: the forecast day whose `gameDay` equals
   the quote's `forecastGameDay`, else the latest estimated day (`today + 8`). Until the player types, the
   field follows the estimate; a typed value wins and is sent as is.
6. **A market loan is followed like an express loan** (the 202 is added to the list and polled until
   disbursed) and invalidates the loans, the rating, the wallet and Home. Any settled loan change also
   invalidates the rating (the market outstanding). `forecast_pending` and `market_capacity_exceeded`
   re-read the rating; the capacity 409's `capacity` and `outstanding` are put into words.
7. **Accessibility.** Every gauge and the score bar is a `role="meter"` with min, max, now and a
   text alternative in `aria-valuetext` ("Reliability: 10 of 40 units, no full gauge yet, 0 points";
   "Score 25: 5 points to BBB (at 30)."). Inputs are labelled, hints tied with `aria-describedby`,
   outcomes in `role="status"` or `role="alert"`, tables with captions and row headers; the forecast
   marks the settled day in text ("Actual"), not by colour alone. Native selects and inputs only.
8. **Pacts.** New interactions in `staffApi.pact.test.ts`, `bankingApi.pact.test.ts` and
   `operationsApi.pact.test.ts`, calling the real api functions, one frozen provider state per variant
   the screens distinguish (training status, `pending` null or set, judgement with and without an
   actual, yesterday `ACTUAL` or `ESTIMATE`, no game day, each error code). Examples follow the
   providers' READY files. In `fleetApi.pact.test.ts` the `PAID`, `REJECTED` and `TIMED_OUT` order reads
   moved onto their own states (P12) and the order status is now exact (the regex is gone).

## Consequences

- `/staff` and `/bank` grow by one and two sections; the look is unchanged (existing card, facts and
  table styles, a few new classes under "round 12" in `styles.css`).
- No pact pins `nextRatingAt: null` (AAA): no frozen state serves it. The schema and the unit tests
  cover it.
- The forecast is a read-only query with no polling; it is re-read on mount and window focus.
