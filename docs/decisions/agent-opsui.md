# Decisions log: Agent 3 (frontend, round 7, branch feature/operations-ui)

Choices made under the standing approval ("take the recommended option, log it"). Each entry:
question, options, chosen, why. The resulting design is in ADR 0024. The contract is
`docs/next/round-7-brief.md` (the Frontend rule, section A point 4, section B "HTTP API", section C,
"Tests that CI must run"). The operations backend and the Home change are built in parallel and were
not available, so every new call is mocked in tests.

## 0. Plan

1. `features/operations/api/operationsApi.ts`: a zod schema for every response of section B
   (route market list and detail, fares PUT, simulation / audit 202, study, results), types by
   `z.infer`, additive fields `.optional()`, `OPERATIONS_ERRORS` with the four fare codes.
   Home: `HomeOperationsSchema` as an additive `operations` block, `.nullable().optional()`.
2. `features/operations/model/queryKeys.ts`: `operationsKeys` (routes list / detail, studies
   detail, results by days) and `operationsMutations`.
3. Plain tested rules in `model/`:
   - `offerLevel.ts`: offer against demand per class, three levels (offer above demand; healthy =
     demand above offer by at most 10 %; demand unmet), with boundary tests.
   - `fares.ts`: fare bounds `ceil(ref / 2) .. floor(2 × ref)`, validation per class, a draft
     from the market, "changeable now?" against the game clock, the cooldown text.
   - `messages.ts`: every `operations.*` code, study statuses, result statuses in plain words.
   - `profit.ts`: Home chip level (profit / loss / unpaid).
4. Hooks (React Query only): `useOperationsRoutes` (list), `useSetFares` (mutation, writes the
   answer, invalidates `operationsKeys.routes.all`), `useStudy` (simulation and audit 202, then
   `usePollUntilSettled` on `GET /studies/{id}` until `COMPLETED` or `CANCELLED`, invalidating
   Home, which carries the wallet, once settled), `useResults(days)`, `useGameNow` (Home's game
   clock through `homeKeys.dashboard()`).
5. UI: `OperationsPage` (`/operations`, linked from the action dock) with one `RouteMarketCard` per
   route: `OfferDemandChart` (three bars, own palette), facts (load factor, demand, offered seats,
   estimated daily profit), `FaresForm`, `StudyPanel`; a `ResultsTable` (7 days, expandable lines).
   Home: `DailyProfitChip` in the top bar.
6. Tests: schemas (valid and invalid per response), colour rule boundaries, fare bounds and
   cooldown text, study poll stop (fake timers) and cancelled case, results table, Home chip in
   each state, accessible labels.
7. ARCHITECTURE.md section 6 frontend tree, ADR 0024, `npm ci ; npm test ; npm run build`,
   `DONE-opsui.md` last.

## 1. Shape of the per-class fields in the route market view

- **Question:** Section B lists "fares, referenceFares, and per class demandPerDay,
  offeredSeatsPerDay, loadFactor, estimatedDailyProfit, faresChangeableAt" without a JSON shape.
- **Options:** (a) one object per field keyed by class (`demandPerDay: { economy, business, first }`),
  matching `fares` and `referenceFares` and the PUT body; (b) a `classes` map with a record per
  class; (c) accept both.
- **Chosen:** (a). `estimatedDailyProfit` (a whole number, may be negative) and `faresChangeableAt`
  (ISO game instant, nullable) are route-level.
- **Why:** The same `{ economy, business, first }` shape the brief already uses for fares and the
  PUT body; one shape keeps the schema strict. Listed as a contract question in DONE.

## 2. Study result shape

- **Question:** `result` is "null until COMPLETED" with no shape given.
- **Options:** (a) per class `{ idealFare, demand, turnover }` (the three figures the source names
  for an audit), keys `economy`, `business`, `first`; (b) a loose `z.record`.
- **Chosen:** (a), `demand` being passengers per day (the unit the rest of the view uses).
- **Why:** Strict parsing (the frontend rule) needs a shape; this is the obvious one. Listed as a
  contract question in DONE.

## 3. "Invalidate Home and the wallet"

- **Options:** (a) invalidate `homeKeys.all` (the wallet is only shown through Home's `wallet`
  block; no `walletKeys` exists in the app); (b) add a wallet feature and key.
- **Chosen:** (a), plus `operationsKeys.results.all` (a study fee does not change results, but a
  refund can arrive with them, so they are marked stale with `refetchType: "none"`).
- **Why:** The app reads the wallet only through the Home dashboard; a new key nobody reads would be
  dead code.

## 4. Game time for the cooldown

- **Question:** `faresChangeableAt` is a game instant; the operations page has no clock of its own.
- **Options:** (a) read Home's dashboard through `homeKeys.dashboard()` (another feature's key, as
  Fleet reads `networkKeys`) and tick locally with `gameTimeAt`; (b) only show the date and let the
  server's 409 decide.
- **Chosen:** (a), with (b) as the fallback when the dashboard or its `gameTime` is missing: the
  inputs stay enabled and the 409 is mapped to a message.
- **Why:** The player sees "next change possible at …" in game time and the Save button is
  disabled while the cooldown runs, without a new endpoint.

## 5. Fare bounds on the client

- **Chosen:** `min = ceil(ref / 2)`, `max = floor(2 × ref)`, whole units; out-of-range or
  non-integer input disables Save with a message per class. The server stays the authority
  (`operations.fare_out_of_range` is still mapped).
- **Why:** Fares are whole cash; rounding inwards never lets the client accept what the server
  refuses.

## 6. Colour rule boundaries

- **Chosen:** for one class with demand `d` and offer `o` per day:
  - `o > d` → `over` ("offer above demand", empty seats);
  - `d ≥ o` and `d ≤ 1.1 × o` → `healthy`;
  - `d > 1.1 × o` → `unmet` ("demand unmet").
  Demand and offer both 0 → `none` (no flights, no demand: nothing to colour).
  Offer 0 with demand > 0 → `unmet`.
- **Why:** The brief's three levels, with each boundary belonging to exactly one level; a test
  sits on each side of each boundary.

## 7. Simulation fee and confirmation

- **Chosen:** the simulation fee is shown before paying as 5,000 cash (`SIMULATION_FEE`, the
  brief's number), and the 202's `cost` replaces it once known. The audit fee depends on the
  destination's traffic stars, which this page does not have: the confirmation says so, and shows
  the last study's cost when there is one. Both go through a confirm step; neither runs on input.
- **Why:** The brief says "button, not live: it costs money".

## 8. Where a study is followed

- **Options:** (a) one study per route card at a time, its id in the card's component state, the
  study itself in the cache (`operationsKeys.studies.detail(id)`); (b) a study list endpoint
  (none exists).
- **Chosen:** (a). Leaving the page stops the poll (the poll rule); the result of a completed study
  stays in the cache for the session.

## 9. Results table

- **Chosen:** `GET /results?days=7` in a table: game day, revenue, costs, profit, status
  (Settled / Unpaid / Pending), one disclosure button per day (`aria-expanded`) that shows its
  route lines (route by `from → to` when the route is in the market list, else the id).
  Results are a read model: `STALE_TIME.live`. The status enum is `SETTLED | UNPAID |
  PENDING_PAYMENT | PENDING`: the brief's table says PENDING, its aggregate says PENDING_PAYMENT;
  both read as "Pending".

## 10. Home daily profit chip

- **Chosen:** `operations` is `.nullable().optional()`; `null` or missing hides the chip. Profit
  `> 0` green "+N", `< 0` red "−N", `0` neutral; `unpaid: true` adds a warning ("Unpaid: not
  enough cash") and the chip turns red whatever the sign. The chip links to `/operations`.
- **Why:** Section A point 4 and C.

## 11. Home `unpaid`: flag or amount

- **Question:** Section A point 4 names the field `unpaid` without a type; `DailyResultUnpaid`
  carries an `amount`.
- **Options:** (a) accept a boolean or a non-negative integer (`z.union`), "unpaid" meaning `true`
  or `> 0`; (b) pick boolean only.
- **Chosen:** (a). With an amount the chip's accessible name also says how much.
- **Why:** Either choice by Agent 2 keeps the app working; a contract error would hide the whole
  Home page. Listed as a contract question in DONE.

## 12. Fare change: re-read or not

- **Options:** (a) write the PUT's answer into the list and mark `operationsKeys.routes.all` stale
  with `refetchType: "none"` (the ARCHITECTURE section 6 mutation rule); (b) refetch at once.
- **Chosen:** (a). The PUT answers the full market view, so the card is current without a read.

## 13. Fare inputs during the cooldown

- **Chosen:** the inputs stay editable (a simulation of other fares is allowed during the cooldown);
  only Save is disabled, linked by `aria-describedby` to "Next fare change possible at … (game
  time)". The card re-enables Save with one timer at the real instant game time reaches
  `faresChangeableAt` (`useWakeAt`, no reads).

## 14. Dock entry

- **Chosen:** an `IconLink` "Operations" (icon `$`) right after Fleet; the disabled placeholders
  keep their order. Expected merge conflict with Agent 2 only if they touch `ActionDock.tsx`.

## 15. Flaky fleet test under load

- **Observed:** on the first full `npm test` run on a loaded machine, the round 6 test "says 'still
  arriving' with Check again" timed out once. It passes alone and on the second full run (54 files,
  471 tests). Not changed: it is not in this slice, and its tuning was already widened in round 6.
