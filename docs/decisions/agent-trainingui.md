# Decision log: frontend agent, round 12 (training and managers, market loans and the rating, the structural forecast)

Branch `feature/training-ui`. Frozen contract: `docs/next/round-12-brief.md` (Rules for all new code,
Part 1 T-b, T-c, T-d, T-e, T-g and the T-h web rows, Part 2 M-a, M-d and the M-e web rows, Part 3).
ADR: `docs/adr/0043-frontend-training-market-loans-forecast.md`. Standing rule: never ask the user;
every (Recommended) option taken; each decision logged here.

## Plan

1. **Staff** (`features/staff`):
   - `api/staffApi.ts`: `StaffSchema` gains `levels`, `training`, `managers` (each `.optional()`),
     `wages` gains `entryPerDay`, `professionalPerDay`, `managerPerDay`, `trainingCost` (each
     `.optional()`); `TrainingSchema` (the 202 and `GET /training/{id}`, `trained` nullable);
     `TRAINING_AREAS`, `TRAINING_STEPS`; plain functions `trainStaff`, `getTraining`; the six new
     `staff.*` codes in `STAFF_ERRORS`.
   - `model/training.ts`: plain rules: area and step labels, eligible workers per (area, step), cost
     preview from `wages.trainingCost`, draft check, gauge progress, level totals, managers coverage
     and warning, the stop condition and words per status (trained shows `trained`).
   - `model/queryKeys.ts`: `staffKeys.training` (`all`, `poll(id)`), `staffMutations.train`.
   - `model/useTraining.ts`: POST, then `usePollUntilSettled` on `GET /training/{id}` until TRAINED,
     REJECTED or TIMED_OUT; a `training.pending` found on load is followed too. Settled: staff
     overview, wallet and Home invalidated; TRAINED also invalidates operations characteristics.
   - `ui/TrainingSection.tsx` (areas, counts, three gauges each), `ui/TrainForm.tsx`,
     `ui/ManagersPanel.tsx`; levels in `WorkforcePanel` next to the round 10 counts.
2. **Characteristics panel**: additive `training` block (as `services`), "+20 from training".
3. **Operations forecast**: `ForecastSchema`, `getForecast()`, `forecastKeys`, `model/forecast.ts`
   (column labels, `ACTUAL` marking, the `today + 8` estimate), `model/useForecast.ts`,
   `ui/ForecastTable.tsx` (used on `/bank`).
4. **Banking**: `RatingSchema`, `MarketQuoteSchema`, `MarketLoanAcceptedSchema`; `LoanSchema` gains
   `kind` and `forecast` (`.nullable().optional()`); `getRating`, `getMarketQuote`, `takeMarketLoan`;
   the new `banking.*` codes; `bankingKeys.rating()`, `bankingKeys.marketQuote(...)`;
   `model/rating.ts` (rating words, score bar, judgement words, capacity, draft check, the 409's
   `capacity` / `outstanding`); `useRating`, `useMarketQuote`; `useLoans.takeMarket` (the 202 is
   followed like an express loan; loans, rating, Home and wallet invalidated); `ui/RatingCard.tsx`,
   `ui/MarketLoanForm.tsx` (forecast prefilled with the `today + 8` estimate); `LoanCard` shows the kind
   and the forecast.
5. **Fleet**: the `PAID`, `REJECTED`, `TIMED_OUT` order interactions move to their own states; the
   status regex is dropped (exact values).
6. **Web pacts** with the frozen states; regenerate after merging both backend branches.
7. Tests, accessibility, ARCHITECTURE.md section 6 frontend tree, ADR 0043, DONE file last.

## Decisions

1. **Additive staff fields are `.optional()`** (`levels`, `training`, `managers`, the new wages);
   `training.pending` and `trained` nullable (and optional). Against an older backend `/staff` shows no
   Training or Managers section. (Rules for all new code: additive fields `.optional()`.)
2. **`useTraining` is its own hook next to `useStaff`** (same pattern as hiring), taking
   `training.pending` from the read model. Settled: staff overview, wallet and Home invalidated; TRAINED
   also invalidates `operationsKeys.characteristics()` (brief: "a paid training invalidates staff,
   characteristics and Home"). `staff.not_enough_trainable_workers` and `staff.training_pending` re-read
   the staff read model.
3. **The characteristics' `training` block is read like `services`** (each key optional, the block
   nullable and optional), shown as "+20 from training" (non-zero only); the hint links to Staff.
4. **`surchargePerDay` is the whole daily surcharge** (all managers), not per manager; the warning names
   it and the uncovered workers (`permanent − managers − covered`). Confirmed by READY-training.md
   (`managers × 40` when `overRatio`).
5. **Gauge `units` is the whole fill**; the bar shows `units mod size` of `size` and the count of full
   gauges, the points as sent. Confirmed by READY-training.md (decision D9 there).
6. **Banking game days are read as text** (`z.union([string, int]).transform(String)`), the brief not
   freezing the type. READY-finance-api.md: ISO dates; pacts use a date regex.
7. **The market-loan form is a separate form with its own bank select** (unlocked banks), checking the
   market capacity left (`marketCapacity − marketOutstanding`), not the bank's `availableToBorrow`
   (M-a: separate from each bank's maximum). The quote is asked without the forecast.
8. **Forecast prefill**: the structural profit of the forecast day equal to the quote's
   `forecastGameDay`, else the latest `ESTIMATE` day (`today + 8`). The field follows the estimate until
   the player types; after a successful loan it goes back to following it.
9. **The forecast lives in `features/operations`** (`getForecast`, `forecastKeys` under the `operations`
   root, `model/forecast.ts`, `useForecast`, `ui/ForecastTable.tsx`) and is shown on `/bank`; rows are the
   four days, columns the five figures (brief: "four days, five columns").
10. **A market loan is taken through `useLoans.takeMarket`**, reusing the disbursement poll; it
    invalidates the loans list, the rating, the wallet and Home. Every settled loan change also
    invalidates the rating (market outstanding). `forecast_pending` / `market_capacity_exceeded` re-read
    the rating; the 409's `capacity` and `outstanding` are worded when present.
11. **Rating and judgement words are ours** (C "Very weak" … AAA "Exceptional"; +4 "Forecast met
    closely", +2 "Forecast met", 0 "Met, but the forecast was far too low: no reward", −2 "Small
    shortfall", −5 "Shortfall", −10 "Large shortfall", `actual` null "No result that day").
12. **Pacts, staff**: area and step exact (frozen enums); invalid area / step sent through a cast
    (`"NOWHERE"`, `"CAPTAIN"`); examples aligned with READY-training.md (untrained 37 jobs / 10 recruits;
    trained state 40 entry and 80 professionals in GROUND, managers over the ratio, so `overRatio` is a
    boolean matcher; every training read is GROUND / ENTRY / 10 / 4,000 under the asked id;
    `not_enough_trainable_workers` with 500 workers).
13. **Pacts, banking**: the rating is matched by the seven-value regex (the "without a result" state
    serves `B`); `invalid_forecast` is a fractional forecast (READY: missing, null or fractional);
    `bank_locked` / `defaulted` on the existing "is refused a loan" state (HARBOUR / MINIBANK). Market
    loans read through `GET /loans` (no loan id needed). No interaction for `nextRatingAt: null`: no
    frozen state serves AAA.
14. **Pacts, fleet (P12)**: `PAID`, `REJECTED`, `TIMED_OUT` on "has a paid order", "has a rejected
    order", "has a timed-out order"; the order status is an exact value in every order interaction.
15. **Pacts, operations**: the `training` block on "has training points" (with the main state's
    `spendingChangeableAt` instant, as READY-training.md serves it); the forecast as a literal array of
    four days (`kind` exact) on its three states; `{ gameDay: null, days: [] }` exact.
16. **Existing BankPage tests** now mock `getRating` and `getForecast` (the market section reads them);
    the round 12 page test asserts the on-screen queries (wallet, rating, loans) by their re-reads, Home
    by `isInvalidated`.
17. **A round 6 fleet test's wait is widened** (`FleetPage.test.tsx`, "gives up polling a pending order
    after the timeout"): it waited 2 s for "Still processing" after a 200 ms poll timeout. Alone it takes
    about 0.6 s; with this round's extra test files running in parallel it took just over 2 s and failed
    twice in the full suite (never alone). The wait is now 5 s within a 10 s test timeout; the behaviour
    tested is unchanged.
