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

