# Final report: Agent 3 (round 8 frontend, branch feature/research-ui)

Status: done, **not verified against a running backend**. research-service, banking-service and
the fleet / operations changes were built in parallel (no web DTO was on their branches when this
started), so every new call is mocked in tests. No docker was run.

In `frontend/web`, `npm ci ; npm test ; npm run build` pass: 65 test files, 596 tests, production
build OK. The build prints Vite's "chunk larger than 500 kB" warning (511 kB, 152 kB gzipped).
On the very first baseline run, before any change, 2 existing tests failed on a loaded machine
(three agents building at once); every later full run passed. Nothing was pushed, `main` was not
touched, no file I did not create was deleted. Only `frontend/web`, ADR 0029, ARCHITECTURE.md
section 6 and the two decision files changed.

## Commits

1. `docs: decision log and plan for the round 8 research and bank UI`
2. `feat(web): shared dialog, clock and debounce; wallet slice with walletKeys`
3. `feat(web): research page with the tree, active research countdown and the Lab`
4. `feat(web): bank page with rate gauge, sparkline, live quote and loan actions`
5. `feat(web): locked aircraft models show the research needed; fleet.model_locked mapped`
6. `feat(web): study fees show the research discount (base struck through, percent)`
7. `feat(web): /research and /bank routes, live Research and Bank links in the action dock`
8. `docs: round 8 frontend decisions`
9. `docs: ADR 0029 frontend research and bank; ARCHITECTURE section 6 frontend tree`
10. `docs: final report for the round 8 research and bank UI` (this file)

## What changed

- **`features/wallet`** (new): `GET /api/wallets/me`, `walletKeys`, `useWallet`,
  `invalidateWallet` (wallet + Home).
- **`features/research`** (new): zod schemas for every section A response, `researchKeys`, plain
  rules (status label/tone, tree grouping, prerequisites by name, effects in words, durations,
  countdown, poll phase, Lab expected cash and checks, messages), `useResearch` (start + active
  research poll: payment → countdown without reads → completion poll until DONE), `useLab`
  (conversion polled until COMPLETED / CANCELLED), `useResearchNames`; `/research` page with
  profile, active research, tree by track and level, confirm dialog, Lab section.
- **`features/banking`** (new): zod schemas for every section B response, `bankingKeys`, plain
  rules (rates, gauge, sparkline, loan draft, shorten preview `ceil(remaining / weeksLeft)`,
  repayment preview, poll stop condition, messages), `useBanks`, `useLoanQuote` (debounced query),
  `useLoans` (take, repay, repay all, shorten, polls), `useLoanDetail`; `/bank` page with
  defaulted banner, bank cards (meter, sparkline, lock with research link), loan form with live
  quote, loan cards with installments, repayments and shorten dialog.
- **Fleet**: `AircraftModel.locked` / `unlockResearchId` (optional), lock UI with research name and
  link, Buy disabled with the reason, `fleet.model_locked` mapped to the same sentence.
- **Operations**: `baseCost` / `discountPercent` (optional) on study responses; struck base fee,
  charged fee and percent while paying and on the result.
- **Shared / app**: `Dialog` and clock hooks moved to `shared/` (fleet re-exports),
  `useDebouncedValue`, `paths.research` / `paths.bank`, routes, dock links; `IconLink` names its
  badge ("Research, 2 new").
- **Tests** (new files): research and banking schema tests (valid + invalid per response, null /
  absent optional fields), rule tests with boundaries, `useResearch` / `useLab` / `useLoans` poll
  stop conditions with fake timers, quote debounce, page tests for research, Lab, bank, locked
  models, discounted fees, error mapping, routing.

## What depends on backend fields

- Research: `GET /api/research` shape of section A. `active.completesAt` drives the countdown
  (without it the page polls at once). Effects follow the event's `{ kind, ref, value }`.
- Lab: conversion `status` (COMPLETED / CANCELLED end the poll; any other name means pending),
  `cash` once completed, optional `cancelReason`.
- Loans: the brief does not freeze the loan body. The UI needs `remaining` and `weeksLeft` for the
  shorten and repayment previews and "still owed", and uses `paymentPending` (or a change of
  `remaining`) to end a repayment poll. Installment `status` values PAID / MISSED (others shown
  as words). See decision log 7 and 9; if ADR 0027 names them differently, change
  `bankingApi.ts`, the fixtures and the schema tests together.
- Fleet: `locked` and `unlockResearchId` on `GET /fleet/models` (ADR 0028).
- Operations: `baseCost` and `discountPercent` on the study 202 and `GET /studies/{id}`.
- Gateway routes `/api/research/**` and `/api/banking/**` (Agents 1 and 2).

## Not done, and why

- No contract test against the producers' real JSON: no backend DTO existed on their branches.
  The integrator should run one once ADRs 0026 to 0028 land.
- Cash-flow UI: out of scope this round (brief section D).
- `totals.cargoUnlocked` is parsed but not shown (no cargo yet).
- Route-level code splitting for the bundle size warning: a separate change.
