# Decisions log: Agent 3 (frontend, round 9, branch feature/progression-ui)

Choices made under the standing approval ("take the recommended option, log it"). Each entry:
question, options, chosen, why. The resulting design is in ADR 0032. The contract is
`docs/next/round-9-brief.md` (the Frontend rule of the acceptance criteria, section A "HTTP API",
B5, B6 and section C). progression-service and the operations / home-view changes are built in
parallel by the progression agent, so every new call is mocked in tests and every new field is
parsed so that the app also works against a backend that does not send it yet.

## 0. Plan

1. **Progression slice** `features/progression` (new):
   - `api/progressionApi.ts`: zod schemas for `GET /progression/standing`, `GET
     /progression/ranking?tier=&page=`, `GET` and `POST /progression/characteristic-points`; types
     by `z.infer`; `PROGRESSION_ERRORS`.
   - `model/queryKeys.ts`: one `progressionKeys` object (standing, ranking by tier and page, points)
     and `progressionMutations.allocate`.
   - plain tested rules: `stars.ts` (star label, "no stars yet", tier label, next threshold text),
     `trend.ts` (arrow and words from position and previous position), `strip.ts` (the 7-day bar
     strip scaling: baseline, bar heights, markers, missing days, text alternative), `ranking.ts`
     (page count, own row: on the page / pinned / absent, ordinal), `points.ts` (allocation draft
     checks: step 10, pool, cap 300, the most that can be allocated), `messages.ts` (every
     `progression.*` code).
   - hooks: `useStanding`, `useRanking(tier, page)` (previous page kept while the next loads),
     `useCharacteristicPoints` + `useAllocatePoints`.
   - UI: `StandingPage` (`/standing`): stars, tier, the seven days behind the average (strip +
     table), the next threshold; `RankingTable` (tier filter, pages of 50, own row highlighted and
     pinned); `PointsPanel` (pool, five characteristics with totals / cap, allocate form, confirm
     dialog "final", errors in words); `ProfitStrip` (shared with Home).
2. **Operations**:
   - `operationsApi.ts`: `CharacteristicsSchema` (`GET /operations/characteristics`), `setSpending`
     (`PUT /operations/spending`), `DailyResultSchema` gains optional nullable `loanCharges` and
     `structuralProfit`; new error codes.
   - `operationsKeys.characteristics()` and `operationsMutations.setSpending`.
   - `model/characteristics.ts`: names, value-to-colour rule, bonus in words, research points share,
     spending draft check, cost effect, cooldown text.
   - `useCharacteristics`, `useSetSpending` (answer into the cache; route markets invalidated).
   - UI: `CharacteristicsPanel` on `/operations` (six values with meter, colour and bonus words, the
     research share, the spending control with the cooldown in game time); `ResultsTable` shows
     loan charges and structural profit columns when any day has them.
3. **Home**: schema gains optional `standing` and `operations.lastSevenDays` (every field optional
   and nullable); widgets `StandingBadge` (stars + tier, "no stars yet"), `RankingTrend` (position of
   players with the 7-day arrow), the `ProfitStrip` (structural profit bars, flown profit markers);
   all hidden or neutral when absent. Dock gains "Standing".
4. **Shared**: `ApiError` carries the ProblemDetail's extra properties (for `changeableAt` of
   `operations.spending_change_cooldown`); `paths.standing`; the route in `App.tsx`.
5. Tests per the brief's list; ARCHITECTURE.md section 6 frontend tree; ADR 0032; DONE file last.

## Decisions

1. **ProblemDetail extra properties.** `changeableAt` arrives as an extension member of the 409's
   ProblemDetail. Options: (a) parse the body twice in the operations api; (b) `ApiError` keeps the
   ProblemDetail's other members in `properties`. **Chosen (b)** (recommended): one place reads
   problems; the field is read with a guard (`typeof === "string"`), and without it the message
   falls back to "wait until the next game day".
2. **Nullability of new response fields.** Every field the brief marks null is `.nullable()`;
   every field added to an existing response (`standing`, `lastSevenDays`, `loanCharges`,
   `structuralProfit`, and every field inside the Home `standing` block, as section C says "every
   field optional and null-tolerant") is `.nullable().optional()`. New endpoints' bodies are parsed
   strictly per the brief (required fields required), except `gameDay` (nullable before the first
   result / snapshot, as the brief says) and `characteristics.gameDay` (nullable: the brief gives no
   value before the first game day; tolerating null costs nothing).
3. **Tier as an enum** `NONE | REGIONAL | CONTINENTAL | GLOBAL` (frozen). Labels are ours: "No
   stars", "Regional", "Continental", "Global". The filter offers "All tiers" (no `tier` parameter)
   plus the four.
4. **No polling.** Nothing on these screens waits for a saga: the allocation and the spending change
   answer 200 with the new state. Standing, ranking, points and characteristics use
   `refetchOnWindowFocus: true` (overriding the client default for these read models only) plus the
   invalidations of decision 5. `usePollUntilSettled` is not used.
5. **Invalidations.** Allocation: the answer is written to `progressionKeys.points()`; invalidated:
   `progressionKeys.points()` (marked stale, `refetchType: "none"`), `operationsKeys.characteristics()`,
   `homeKeys.all`. Spending change: the answer is written to `operationsKeys.characteristics()`;
   invalidated: `operationsKeys.characteristics()` (stale, no refetch) and `operationsKeys.routes.all`
   (the markets' estimates depend on the costs).
6. **Home trend.** Home's `standing.positions` lists the last positions (oldest first). The
   "previous position" of the 7-day trend is the oldest listed position when there are at least two
   entries (the first of the 7-day window), else null (no arrow). Lower position number = better =
   arrow up.
7. **Home strip.** Bars are the `structuralProfit` of `operations.lastSevenDays`; the flown
   `profit` is a marker line on the same scale. A null `structuralProfit` (round 7/8 events) draws
   the bar as missing (dashed outline), the marker still shows. The scale puts the zero baseline at
   `maxNegative / (maxPositive + maxNegative)` of the height so gains go up and losses go down;
   all-zero data gives a flat baseline. On `/standing` the same strip draws a `recorded: false` day
   as missing with no marker.
8. **Ranking paging.** `pageCount = max(1, ceil(players / pageSize))` where `players` is read as the
   number of players in the (filtered) ranking. Previous / Next buttons and "Page n of m"; changing
   the tier resets to page 0. The previous page stays on screen while the next one loads
   (`placeholderData: keepPreviousData`).
9. **Own row.** Highlighted when `me.playerId` is on the page (class plus "(you)" text). When `me`
   is not null and not on the page, it is pinned in a separate `tbody` under the page, after a gap
   row. `me` null: nothing pinned. Only `displayName` is shown about any player.
10. **Allocate control.** One form: characteristic select (the five), a number input in steps of 10
    (min 10, max the most allocatable), "Allocate…" opens a confirm dialog that says the allocation
    is final. Client checks mirror the server (positive multiple of 10, not above the pool, total not
    above the cap); the server's codes are mapped to words.
11. **Value colour rule.** Characteristic values 0..1000: `< 400` poor (red), `400..599` average
    (neutral), `>= 600` good (green). Boundaries 399 / 400 / 599 / 600 are tested. Ours; the bonus
    is 0 at 500, so the neutral band is centred on it.
12. **Bonus in words.** From `bonuses` (percentages up to 2 decimals, signed): "+3.2 % economy
    demand on routes under 3,000 km"; 0 → "No effect yet on …"; `EXTRAS` "+2.5 cash extra per
    passenger and leg" or "No extra revenue (below 500)"; `SAFETY` "No bonus yet". The spending
    level's cost effect is shown from `costPercent` next to the control ("Flight costs +5 %").
13. **Spending control.** A labelled number input −500..+500 (whole numbers) and "Apply". Locked
    while `spendingChangeableAt` is in the future in game time (Home's game clock, as the fares);
    with an unknown clock the server's 409 decides. The hint always says "applies from the next game
    day"; the cooldown says "Next change possible at … (game time)".
14. **Results.** `ResultsTable` adds "Loan charges" and "Structural profit" columns only when at
    least one day carries a non-null value; a day without it shows "—".
15. **Where `ProfitStrip` lives.** `features/progression/ui/ProfitStrip.tsx` with the scaling rule in
    `features/progression/model/strip.ts`; Home imports both (Home already imports operations' rules).
16. **Characteristic names** live in `features/operations/model/characteristics.ts` (Operations
    owns the characteristics, brief section B); progression's points panel imports them.
17. **Home tier as a string.** Home's `standing.tier` is parsed as a string, not the enum: an
    unexpected value must not fail the whole Home read (every Home section would go). The badge
    uses a known tier as is and derives an unknown or missing one from the stars. `/standing`
    parses the tier strictly (its own endpoint, its own error state).
18. **Existing operations tests** now mock `getCharacteristics` in their `beforeEach` (the page reads
    it on mount); no assertion changed.

## Verification notes

- `npm ci ; npm test ; npm run build` in `frontend/web`: 74 test files, 755 tests, build OK. The
  build prints Vite's "chunk larger than 500 kB" warning (540 kB, 160 kB gzipped; 511 kB in round
  8): not new, not addressed (code splitting is a separate change).
- Two existing real-timer polling tests (`FleetPage.round6` "still arriving", `NetworkPage` "still
  processing") failed once each while other agents were building on the same machine; they passed
  in isolation twice and in the following full run. Nothing in this round touches their code path.
- Not run against a backend (no docker this round): every new call is mocked.
