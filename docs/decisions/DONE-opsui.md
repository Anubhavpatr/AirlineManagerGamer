# Final report: Agent 3 (round 7 frontend, branch feature/operations-ui)

Status: done, **not verified against a running backend**. operations-service and the home-view
change were built in parallel, so every new call is mocked in the tests. No docker was run.

In `frontend/web`, `npm ci ; npm test ; npm run build` pass: 54 test files, 471 tests, and the
production build is OK. On the first full run, one round 6 fleet test ("still arriving") timed out
on a heavily loaded machine. It passed alone and on the second full run (decision log 15). Nothing
was pushed and `main` was not touched. No backend, migration, gateway, compose, CI or Gradle file
changed. The only docs changed are ADR 0024, the ARCHITECTURE.md section 6 frontend tree and the
two decision files.

## Commits

1. `docs: decision log and plan for the round 7 operations UI`
2. `feat(web): operations api schemas, query keys, rules and hooks`
3. `feat(web): operations page with offer-against-demand chart, fares, studies and results`
4. `feat(web): daily profit chip on Home from the additive operations block`
5. `test(web): operations schemas, rules, study polling, page and Home profit chip`
6. `docs: ADR 0024 frontend operations; ARCHITECTURE section 6 frontend tree`
7. `docs: final report for the round 7 operations UI` (this file)

## What changed

**New slice `features/operations/`**
- `api/operationsApi.ts`: a zod schema and a function for every endpoint in section B, `OPERATIONS_ERRORS`.
- `model/queryKeys.ts`: `operationsKeys` and `operationsMutations`.
- Plain, tested rules:
  - `offerLevel.ts`: the three-level colour rule, with tests on both sides of each boundary.
  - `fares.ts`: fare bounds, draft validation, the cooldown in game time, game ↔ real time.
  - `messages.ts` and `profit.ts`.
- Hooks:
  - `useOperations.ts`: markets, results, `useSetFares` and Home's game clock.
  - `useStudies.ts`: simulation and audit (202), then `usePollUntilSettled` until COMPLETED or
    CANCELLED. Home is invalidated on the 202 and again when the study settles.
- UI:
  - `OperationsPage` and `RouteMarketCard`.
  - `OfferDemandChart`: our own palette, with the level also in words.
  - `FaresForm`: labelled, bounded inputs. Save is locked during the cooldown, which shows
    "Next fare change possible at … (game time)".
  - `StudyPanel`: a confirm step showing the fee, then progress, "Still processing / Check again",
    the result per class and its age.
  - `ResultsTable`: 7 days, statuses, expandable per-route lines.

**Home**
- `HomeOperationsSchema`: an additive `operations` field, `.nullable().optional()`.
- `dailyProfit.ts` and `DailyProfitChip`: green, red or neutral, with a "⚠ Unpaid" warning, and
  hidden when the block is null or missing. The chip links to `/operations`.
- An "Operations" link in the action dock.

**Shared**
- `paths.operations` and the route in `App.tsx`.
- Styles appended to `app/styles.css`, using the existing look.

## What depends on backend fields

| Frontend feature | Needs | Without it |
|---|---|---|
| Route cards | `GET /api/operations/routes` with the shape in decision 1 | contract error message on the page |
| Cooldown | `faresChangeableAt` (game instant) + Home `gameTime` | no gameTime: Save stays enabled, server 409 is mapped |
| Studies | `POST …/simulations`, `POST /audits` (202 `{studyId,status,cost}`), `GET /studies/{id}` with `result` per decision 2 | errors shown in the card |
| Results | `GET /results?days=7` | error with Try again |
| Home chip | `operations` block in `GET /api/home/me` | hidden |

Contract questions for Agents 1 and 2 (the brief gives no JSON shape for these):

1. Per-class route fields: are they `demandPerDay: { economy, business, first }`, the same for
   `offeredSeatsPerDay` and `loadFactor`, with `estimatedDailyProfit` and `faresChangeableAt` per
   route (decision 1)?
2. Study `result`: is it `{ economy|business|first: { idealFare, demand, turnover } }`, with
   `demand` per day (decision 2)? Is `gameDay` / `ageGameDays` null while pending?
3. Home `operations.unpaid`: a boolean or an amount? Both are accepted (decision 11).
4. The result status for a day still waiting: `PENDING` or `PENDING_PAYMENT`? Both are accepted.
5. The study cancel reason: is it sent as `cancelReason` (optional)?

## Not done, and why

- **Per-aircraft profit (`GET /routes/{routeId}`).** The schema and api function exist and are
  tested, but no screen uses them yet. The brief's frontend section does not ask for it.
- **Exact audit fee before paying.** The fee depends on the destination's traffic stars, which the
  operations API does not send. The confirm step says so and shows the last audit's cost when
  there is one.
- **Checks against the real backend and in a browser.** The backend was not available, and the
  rules said not to run docker. The layout at 760 px and below was checked as CSS only, not on
  screen.
- **`npm audit` warnings** from `npm ci` were left alone. They come from dev dependencies, and
  changing versions is outside this task.
