# Final report: Agent 3 (round 9 frontend, branch feature/progression-ui)

Status: done, **not verified against a running backend**. progression-service and the operations /
home-view changes are built in parallel by the progression agent, so every new call is mocked in
tests. No docker was run, no pact-js was added (round 10).

In `frontend/web`, `npm ci ; npm test ; npm run build` pass: 74 test files, 755 tests, production
build OK (Vite's "chunk larger than 500 kB" warning, 540 kB / 160 kB gzipped, was already there in
round 8 at 511 kB). Two existing real-timer polling tests failed once on a loaded machine and passed
on every rerun (decision log, verification notes). Nothing was pushed, `main` was not touched, no
file I did not create was deleted. Only `frontend/web`, ADR 0032, the ARCHITECTURE.md section 6
frontend tree and the two decision files changed.

## Commits

1. `docs(web): round 9 progression UI plan and decisions`
2. `feat(web): ApiError keeps the ProblemDetail's extra members as properties`
3. `feat(web): progression api schemas, keys and plain rules (stars, trend, strip, ranking, points)`
4. `feat(web): operations characteristics panel, spending level and structural results`
5. `feat(web): /standing page with stars, ranking and research points allocation`
6. `feat(web): Home stars badge, ranking trend and 7-day structural profit strip`
7. `feat(web): route /standing and the Standing dock link`
8. `docs: ADR 0032 frontend progression and the section 6 frontend tree`
9. `docs(web): round 9 progression UI decisions 17-18 and verification notes`
10. `docs: final report for the round 9 progression UI` (this file)

## What changed

- **`features/progression`** (new): `progressionApi.ts` (standing, ranking page, characteristic
  points GET / POST, `PROGRESSION_ERRORS`), `progressionKeys` / `progressionMutations`, plain rules
  (`stars`, `trend`, `strip`, `ranking`, `points`, `messages`), `useProgression.ts` (standing,
  ranking with the previous page kept, points, allocate), `StandingPage` (`/standing`) with
  `RankingTable`, `PointsPanel`, `StarsBadge`, `ProfitStrip`.
- **Operations**: `CharacteristicsSchema`, `getCharacteristics`, `setSpending`, two error codes;
  `DailyResultSchema` gains optional nullable `loanCharges` and `structuralProfit`;
  `operationsKeys.characteristics()`, `operationsMutations.setSpending`; `model/characteristics.ts`
  (names, colour rule, bonus words, research share, spending checks, cooldown); `useCharacteristics`
  / `useSetSpending`; `CharacteristicsPanel` on `/operations`; `ResultsTable` shows loan charges and
  structural profit when present.
- **Home**: schema gains `standing` (every field optional and nullable, tier a plain string) and
  `operations.lastSevenDays`; `model/standing.ts`; `StandingWidget` (stars and tier badge, "no stars
  yet", position with the 7-day arrow, the 7-day strip with the flown profit as markers); dock link
  "Standing".
- **Shared**: `ApiError.properties` (the ProblemDetail's other members, for `changeableAt`);
  `paths.standing`; the route in `App.tsx`; styles for the new widgets in the existing palette.
- **Invalidation**: allocation → points (answer cached), `operationsKeys.characteristics()`,
  `homeKeys.all`; spending → characteristics (answer cached), `operationsKeys.routes.all`. No
  polling; the four new read models refetch on window focus.

## Tests added

Schema tests (valid, invalid, null and absent variants) for standing, ranking, points,
characteristics, the result additions and the Home blocks; rule tests with boundaries for stars and
tiers, next threshold, trend arrow and ordinals, the strip scaling (gains only, losses only, mixed,
markers, missing, all zero), paging and own row, allocation (step, pool, cap), value colour
(399/400/599/600), bonus wording at 0 and ±max, research share, spending bounds (±500/±501),
`changeableAt` from the 409; screen tests for the stars badge, the seven days with a missing day,
tier filter and paging, highlighted and pinned own row, the allocate control with its final confirm
and the four mapped errors, the characteristics panel, spending bounds, save, cooldown lock and the
two mapped errors, the results columns, the Home badge / ranking / trend / strip with absent and null
blocks, and the `/standing` route and dock link.

## Depends on backend fields (check when merging the progression agent's branch)

- `GET /api/progression/standing`, `/ranking?tier=&page=`, `GET` / `POST /characteristic-points`
  exactly as brief section A (required fields required; `gameDay`, `next`, `me` nullable). Ranking
  `tier` parameter omitted for "all"; `players` read as the count of the filtered ranking for paging
  (decision 8) — if it is the total of all tiers, the page count over-counts under a filter.
- `GET /api/operations/characteristics` and `PUT /operations/spending` as B5; `gameDay` tolerated
  null. The cooldown 409 is expected to carry `changeableAt` as a ProblemDetail property; without it
  only the message shows, and the next read's `spendingChangeableAt` locks the control.
- `GET /operations/results`: `loanCharges`, `structuralProfit` (optional).
- `GET /api/home/me`: `standing { stars, tier, sevenDayAverage, gameDay, position, players,
  positions[{gameDay, position}] }` and `operations.lastSevenDays[{gameDay, profit,
  structuralProfit}]`. The Home trend compares the current position with the **oldest** listed
  position (decision 6), assuming `positions` is oldest first.

## Not done, and why

- **Not run against the real services**: no docker this round and the backend is built in parallel.
- **pact-js** for the frontend: round 10 by the brief (P-d.2).
- **Code splitting** for the bundle-size warning: pre-existing, outside this round's scope.
- The "Frontend data layer" paragraph of ARCHITECTURE.md section 6 still says "no refetch on window
  focus" as the client default (true); the per-query override for the four round 9 read models is
  recorded in ADR 0032 and the tree, not in that paragraph (only the tree is this agent's to edit).
