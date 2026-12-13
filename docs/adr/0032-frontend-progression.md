# ADR 0032: Frontend progression: stars, ranking, research points, characteristics and spending

- Status: accepted
- Date: 2026-12-14
- Builds on: ADR 0010 (polling rule), ADR 0013 / 0022 (frontend conventions, game-time countdowns),
  ADR 0024 (frontend operations), ADR 0029 (frontend research and bank), the round 9 brief
  (`docs/next/round-9-brief.md`: the Frontend rule of the acceptance criteria, section A "HTTP API",
  B5, B6 and section C). Backend: ADR 0030 (progression context) and 0031 (operations and Home
  changes), written in parallel by the progression agent.
- Decision log: `docs/decisions/agent-progressionui.md`.

## Purpose

Round 9 tells the player how well their airline does over time and against the others: stars from
the 7-day average structural profit, a daily ranking, research bonus points that raise passenger
characteristics, and a spending level that trades costs for comfort and reliability. The web app
gets `/standing`, a characteristics panel on `/operations`, the structural figures in the results,
and a standing strip on Home. It was built against the frozen API shapes while progression-service
and the operations / home-view changes were written; every api call is mocked in tests.

## Decisions

1. **A new slice `features/progression`, same shape as the others.** `progressionApi.ts` (standing,
   ranking page, characteristic points GET and POST; `PROGRESSION_ERRORS`), `progressionKeys`
   (`standing`, `ranking.page(tier, page)`, `points`) and `progressionMutations.allocate`, plain
   rules (`stars`, `trend`, `strip`, `ranking`, `points`, `messages`), hooks in `useProgression.ts`,
   and `StandingPage` with `RankingTable`, `PointsPanel`, `StarsBadge` and `ProfitStrip`.
2. **Operations owns the characteristics on screen as in the backend.** `operationsApi.ts` gains
   `CharacteristicsSchema`, `getCharacteristics`, `setSpending` and the two new error codes;
   `operationsKeys.characteristics()` and `operationsMutations.setSpending`; the names, colour rule,
   bonus wording, research share and spending checks are in `operations/model/characteristics.ts`
   (progression's points panel imports the names from there).
3. **Tolerant parsing of everything additive.** New endpoints are parsed as the brief freezes them;
   every field added to an existing response (`standing` and all of its fields, `lastSevenDays`,
   `loanCharges`, `structuralProfit`) is `.nullable().optional()`, so the app runs against a backend
   that does not send them yet. Home's `standing.tier` is a plain string: an unexpected tier must not
   fail the whole Home read; the badge then derives the tier from the stars.
4. **No polling.** Nothing here waits for a saga: an allocation and a spending change answer 200 with
   the new state. The four new read models refetch on window focus (overriding the client default
   for them only) and on invalidation. `usePollUntilSettled` is not used.
5. **Invalidation.** An allocation writes its answer to `progressionKeys.points()` and invalidates
   `operationsKeys.characteristics()` and `homeKeys.all`. A spending change writes its answer to
   `operationsKeys.characteristics()` and invalidates `operationsKeys.routes.all` (the markets'
   estimates depend on the costs). A 409 of either re-reads its own key.
6. **ProblemDetail properties.** `ApiError` keeps the problem's other members in `properties`, so the
   cooldown's `changeableAt` is read (with a type guard) and shown in game time; without it the
   message alone says to wait until the next game day.
7. **Rules as plain functions with boundary tests.** Value colour: `< 400` poor, `400..599` average,
   `>= 600` good. Bonus wording from `bonuses` (signed, up to 2 decimals, "No effect …" at 0, extras
   in cash, Safety "No bonus yet"). Stars: "no stars yet" at 0 or unknown; tiers 1–3 / 4–6 / 7–10.
   Trend: lower number = up; no arrow without a previous position (Home: the oldest of at least two
   `positions`). Strip: one scale for bars and markers, zero line at
   `maxNegative / (maxPositive + maxNegative)`, a missing or unrecorded day drawn as a dashed outline,
   all-zero data flat. Ranking: `max(1, ceil(players / pageSize))` pages; own row on the page,
   pinned under it, or absent. Points: positive multiples of the step, not above the pool, total not
   above the cap.
8. **Screens.**
   - Home: `StandingWidget` between the top bar and the globe: a link to `/standing` with the stars
     and tier badge and the position "3rd of 120 ▲ 6", then the 7-day strip (structural profit bars,
     flown profit markers). Each part hides on its own when its data is missing; the badge says
     "no stars yet". The dock gains "Standing".
   - `/standing`: stars, average, next threshold, the seven days (strip and table); the ranking with
     a tier filter (All, No stars, Regional, Continental, Global), Previous / Next pages of 50 (the
     previous page stays while the next loads), own row highlighted "(you)" or pinned under a gap
     row, displayName only; the research points pool, the five totals against the cap with meters,
     and one allocate form whose confirm dialog says the allocation is final.
   - `/operations`: a characteristics section between the routes and the results: six cards (value,
     colour band in words for screen readers, bar with the research share, bonus in words, research
     points), then the spending level input −500..+500 with the cost effect, "applies from the next
     game day", and the cooldown in game time (locked until then, one wake-up timer, no ticking).
   - Results: "Loan charges" and "Structural profit" columns when any day carries them; "—" for a
     day without.
9. **Accessibility.** Every input and select has a label; buttons carry their action ("Allocate 50
   points", "Apply spending level", "Next page"); the strip is one `role="img"` named by the whole
   series in words; meters and bars are named or hidden next to their text; the confirm dialog is
   the shared modal (focus trap, Esc).

## Consequences

- The app works against a round 8 backend: the new sections show their loading error or stay hidden
  (Home), and nothing else breaks. Against the round 9 backend the only assumptions beyond the brief
  are logged in the decision log (Home trend source, `players` as the filtered count, the colour
  bands).
- Round 10 adds pact-js for the frontend (brief P-d.2); the zod schemas stay and the pact examples
  will be parsed by them.
