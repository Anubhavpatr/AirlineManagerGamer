# ADR 0024: Frontend operations page, fares, studies, results and the Home profit chip

- Status: accepted
- Date: 2026-12-13
- Builds on: ADR 0010 (polling rule), ADR 0013 / 0016 / 0022 (frontend fleet, hubs and audits,
  round 6), the round 7 brief (`docs/next/round-7-brief.md`, the Frontend rule, sections A.4, B
  "HTTP API" and C). Backend: ADR 0017 (operations context), ADR 0023 (upstream and Home).
- Decision log: `docs/decisions/agent-opsui.md`.

## Purpose

Round 7 makes flying pay. The web app gets an `/operations` page where the player sees, per open
route, demand against offer per seat class, sets fares, pays for a simulation or an audit, and reads
the last seven game days of results; Home shows the last day's profit. It was built against the
frozen API shapes while operations-service and home-view were being written, with the api module
mocked in tests.

## Decisions

1. **A `features/operations` slice.** `api/operationsApi.ts` holds a zod schema per response
   (`RouteMarket`, `RouteMarketDetail`, `StudyAccepted`, `Study`, `DailyResult`), types by
   `z.infer`, additive fields `.optional()`, and `OPERATIONS_ERRORS`. Per-class figures use the
   `{ economy, business, first }` shape of the fares (decision 1); the study result is per class
   `{ idealFare, demand, turnover }` (decision 2).
2. **Keys.** `operationsKeys` (`routes.list/detail`, `studies.detail`, `results.list(days)`) and
   `operationsMutations` (`setFares`, `requestStudy`) are the only keys of the slice. The cooldown
   clock reads Home's dashboard through `homeKeys.dashboard()` (another feature's key, decision 4).
3. **Rules are plain functions,** unit-tested:
   - `offerLevel(demand, offer)`: `over` when offer > demand; `healthy` when demand ≥ offer and
     ≤ 1.1 × offer; `unmet` above that; `none` when both are 0. Every boundary has a test on each
     side. Our own palette: blue (offer above demand), green (healthy), orange (demand unmet), and
     the level always in words too.
   - `fares.ts`: bounds `ceil(ref / 2) .. floor(2 × ref)`, per-class errors, `faresChangeable`,
     `cooldownText` ("Next fare change possible at … (game time)"), game/real time conversion.
   - `messages.ts`: the five `operations.*` codes, study statuses and cancel reasons, result
     statuses, study age. `profit.ts`: signed amounts and tone. Home's `dailyProfit.ts`: the chip.
4. **Fares.** A whole-cash input per class (`min`, `max`, `step=1`, labelled "Economy fare", hint
   with the range and reference). Save is disabled while the draft is invalid, unchanged, saving,
   or during the cooldown; the form re-enables at the real instant game time reaches
   `faresChangeableAt` (one `useWakeAt` timer). The PUT answer replaces the route in the list and
   every `operationsKeys.routes` key is marked stale (`refetchType: "none"`).
5. **Studies.** Simulation (fee 5,000 shown on the button) and audit go through a confirm step; no
   request runs while typing. The 202 seeds the study; `usePollUntilSettled` reads
   `GET /studies/{id}` until COMPLETED or CANCELLED, with "Still processing / Check again" after
   the timeout. Home (which carries the wallet; there is no wallet key) is invalidated on the 202
   and once more when the study settles; results are marked stale. One followed study per route
   card, kept for the visit.
6. **Results.** `GET /results?days=7` in a table (game day, revenue, costs, signed profit, status
   Settled / Unpaid / Pending), one `aria-expanded` disclosure per day for its route lines.
   `PENDING` and `PENDING_PAYMENT` both read as Pending.
7. **Home chip.** `operations` is `.nullable().optional()` in `HomeDashboardV1Schema`; null or
   missing hides the chip. Green for a profit, red for a loss, neutral at 0; `unpaid` (a flag or an
   amount, decision 11) adds "⚠ Unpaid" and turns it red. The chip links to `/operations`.
8. **Navigation.** `paths.operations`, a route in `App`, and an "Operations" link in the action dock.

## Consequences

- When ADR 0017 or 0023 settle a shape differently (decisions 1, 2, 11), change
  `operationsApi.ts` / `homeApi.ts`, the fixtures and the schema tests together.
- The client's fare bounds copy the brief's rule; the server stays the authority and its
  `operations.fare_out_of_range` is still mapped.
- Without `gameTime` on Home, the cooldown cannot be timed: Save stays enabled and the server's
  `operations.fare_change_cooldown` is shown.
- `GET /routes/{routeId}` (per-aircraft profit) has a schema and an api function but no screen yet.
