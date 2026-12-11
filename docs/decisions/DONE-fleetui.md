# Final report: Agent 3 (frontend fleet, branch feat/fleet-ui)

Status: done. `cd frontend/web && npm ci && npm test && npm run build` all pass: 24 test files,
170 tests (54 new), no `act` warnings, production build OK. Nothing pushed or merged. No backend,
gateway, compose, Gradle or CI files touched.

## Commits

1. `feat(web): fleet API client and model (cabin rule, polling, fleet hook)`
2. `feat(web): fleet page with catalogue, buy form, fleet list and dialogs`
3. `feat(web): /fleet route and live Fleet entry on Home with its count`
4. `docs: ADR 0013 frontend fleet, fleet slice in the frontend tree, decision log`
5. `docs: final report for the fleet UI` (this file)

## Files changed

New, `frontend/web/src/features/fleet/`:
- `api/fleetApi.ts` (+ test): typed client for every endpoint in the frozen contract, `FLEET_ERRORS`.
- `model/cabinRules.ts` (+ test): the 1:2:3 cabin rule, class caps, slider clamping, messages.
- `model/pollAircraft.ts` (+ test, fake timers): poll until the order or check is paid; 1.5 s / 30 s.
- `model/useFleet.ts` (+ test, fake timers): list, buy, assign, unassign, cabin, checks, polling,
  "still processing", re-read after 409.
- `model/useCatalogue.ts`, `model/useActiveRoutes.ts` (ACTIVE routes via `features/network/api`).
- `model/messages.ts` (+ test): every `fleet.*` code, cancel reasons, wear, age band, haul, runway.
- `ui/FleetPage.tsx` (+ test), `Catalogue`, `BuyForm`, `CabinForm`, `CabinSliders` (+ test),
  `AssignForm`, `FleetList`, `WearBar`, `Dialog`.
- `testing/fixtures.ts`: test data only.

Changed:
- `src/app/App.tsx` (+ `App.test.tsx`): route `/fleet` behind the auth guard.
- `src/shared/routing/paths.ts`: `fleet: "/fleet"`.
- `src/shared/ui/IconLink.tsx`: optional `caption` / `description` (additive).
- `src/features/home/api/homeApi.ts`: `fleet?: { aircraft, unassigned } | null` (additive).
- `src/features/home/ui/ActionDock.tsx`, `HomePage.tsx` (+ `HomePage.test.tsx`): Fleet is a link to
  `/fleet` with a count caption only when `fleet` is not null.
- `src/app/styles.css`: a `/* fleet */` block and mobile rules.
- `ARCHITECTURE.md`: section 6 frontend tree only.
- `docs/adr/0013-frontend-fleet.md`, `docs/decisions/agent-fleetui.md`, this file.

## Decisions (details in docs/decisions/agent-fleetui.md and ADR 0013)

- Active routes come from `listRoutes` in `features/network/api`, filtered to ACTIVE, through a small
  `useActiveRoutes` hook. `useNetwork` was not reused because it polls and closes routes.
- Cabin sliders keep a fixed scale per class and clamp every change, so the client can't produce
  an invalid layout. They show units used and left, and offer "Fill the rest with Economy". The
  server's `fleet.invalid_cabin` appears under the sliders.
- Buy, assign and cabin forms open in an accessible modal `Dialog`. It moves focus in and back,
  keeps Tab inside, and closes on Esc.
- The assign cap comes from `GET /api/fleet/models?routeId=` for the route picked in the dialog. The
  browser never does the weekly-hours maths.
- Check buttons are disabled only while a check is pending or a command is running. They are not
  disabled below 10 % wear, because that threshold isn't in the contract. Assign is disabled at
  ≥ 80 % wear ("Too worn to fly").
- The Home count is a caption ("3 · 1 idle") and not the red notification badge. Its accessible
  name is "Fleet, 3 aircraft, 1 unassigned".
- No waiting on Home for a fresh fleet count after leaving /fleet. The lag is under a second and
  harmless.
- Not checked in a real browser: there is no fleet backend yet, and I didn't want to start a mock
  server on the shared :8080.

## Contract questions (nothing was changed)

1. **Why did a check end?** After a check, `pendingCheck` goes back to null both when the check is
   paid and when the wallet rejects it. The UI can't tell the player "check failed: not enough
   cash". Proposal (additive): `lastCheck: { type, outcome: "COMPLETED"|"REJECTED", reason } | null`.
2. **`cancelReason` values** are not listed. The UI maps `wallet.insufficient_funds` and
   `fleet.payment_timeout` (assumed name, by analogy with `network.payment_timeout`). Other values
   get a generic sentence. Agent 1: please confirm the timeout reason code.
3. **Why a model does not fit.** `fits: false` doesn't say whether range or runway is the problem.
   The UI works it out from the route distance. An additive `misfit: "range"|"runway"|null` would
   be exact.
4. **Rules the UI has to guess.** The take-off limit (80 %) and the check threshold (10 %) are not
   in the contract. Optional additive flags `canFly` / `checkAllowed` on `aircraft` would remove
   the guesswork.
5. **`GET /models?routeId=` for a route that isn't active or isn't the player's.** What it returns
   (404, 409 or `fits: false`) is not specified. The UI only sends ACTIVE routes of the player, and
   shows any error in words.
6. **Registration while PENDING_PAYMENT.** The contract doesn't say if it is set at order time. The
   UI shows "New aircraft" while it is empty.

## What Agent 4 must watch when merging

- **ARCHITECTURE.md section 6:** I changed only the frontend tree (`app/` line, `shared/ui` line,
  `homeApi.ts`, `ActionDock.tsx`, the `network/` connectors from `└──` to `├──`, and the new `fleet/`
  block). Agent 2 adds the `fleet` field to the response contract in the same section, and Agent 1
  adds events and context rows elsewhere. Keep every agent's lines.
- **ADR numbers:** this branch adds 0013 only. 0011 is fleet-service (Agent 1). Check that no other
  branch also uses 0013.
- **Contract check:** compare `fleetApi.ts` with fleet-service's DTOs. Field names must match
  exactly: `fits`, `maxWeeklyRotations`, `wearPercent`, `ageBand`, `pendingCheck`, `cancelReason`,
  `check` in the check 202, and `type` in the check request. Also check that the 202 for a check
  makes `GET /aircraft/{id}` show `pendingCheck` at once, because the page polls on that.
- **Home:** `homeApi.ts` treats a missing `fleet` field as null, so the merge order with Agent 2
  doesn't matter.
- **Smoke test:** open `/fleet` at desktop and at ~375 px width. Buy a model, watch it go from
  "Awaiting payment" to "In service", assign it to an active route, run Check A, and check the Home
  Fleet caption.
- No new npm dependencies. `package-lock.json` is unchanged.
