# ADR 0013: Frontend Fleet page

- Status: accepted
- Date: 2026-12-11
- Builds on: ADR 0007 (frontend routing), ADR 0010 (frontend network), the fleet-service brief
  (phase 6a, "HTTP API", "Domain model" and "Building it with three agents"); fleet-service itself
  is ADR 0011.

## Purpose

The player buys, configures, assigns and maintains **Aircraft** from the web app. The page talks to
fleet-service (`/api/fleet/**`) and reads the player's **Routes** through the network slice's API
client. Home's Fleet button becomes live and shows the counts from the additive `fleet` field of
`GET /api/home/me`. No backend changes; the frontend was built against the frozen contract while
fleet-service was being written, with `fetch` mocked in tests.

## Decisions

1. **`features/fleet` slice, same shape as Network.**
   - `api/fleetApi.ts`: `listModels(routeId?)`, `buyAircraft` (202 `{aircraftId, status, price}`),
     `listAircraft`, `getAircraft`, `reconfigureCabin`, `assignAircraft`, `unassignAircraft` (204),
     `requestCheck` (202 `{aircraftId, check, cost}`). Types `AircraftModel`, `Aircraft`,
     `CabinLayout`, `Assignment`, `CheckType` mirror the contract field for field; every error code
     is in `FLEET_ERRORS`.
   - `model/`: `cabinRules` (pure), `pollAircraft` (pure), `useFleet`, `useCatalogue`,
     `useActiveRoutes`, `messages`.
   - `ui/`: `FleetPage` owns every hook. `Catalogue`, `BuyForm`, `CabinForm`, `CabinSliders`,
     `AssignForm`, `FleetList`, `WearBar` and `Dialog` only get props and never fetch.
2. **Routes come from the network slice.** `useActiveRoutes` calls `listRoutes` from
   `features/network/api/networkApi` and keeps the `ACTIVE` ones; there is no second routes client.
   The fleet slice imports only the network slice's *api* module, not its hooks or UI.
   `useNetwork` was not reused because it also opens/closes routes and polls pending ones, which
   the fleet page must not do.
3. **Route `/fleet`** in `shared/routing/paths.ts`, behind the existing auth guard in `App`. It has
   a plain "Back to Home" link: the Home fleet counter is not waited for (unlike routes in
   ADR 0010) because a lagging count is harmless and corrects itself on the next load.
4. **Catalogue for a route.** A select lists "No route" and the player's active routes. Picking one
   reloads `GET /api/fleet/models?routeId=`; each model then shows "Fits this route" / "Does not
   fit" (with "Range too short" when the route distance says so, otherwise "a runway is too
   short") and "Up to N round trips a week". A checkbox "Only models that fit this route" filters
   the list. Model facts are in words: haul class from range (short < 3,000 km ≤ medium <
   7,000 km ≤ long; display only), range, cruise speed, "Needs runway category N or higher at
   both airports", price, cabin units and class caps, check costs.
5. **Cabin sliders enforce the rule; the server stays authoritative.** One range input per class on
   the class's own scale (Economy `cabinUnits`, Business `min(maxBusiness, cabinUnits/2)`, First
   `min(maxFirst, cabinUnits/3)`). A change is clamped to the room the other classes leave, so the
   sliders cannot produce an invalid layout; the space used and left is shown as text and a
   `<meter>`, and "Fill the rest with Economy" uses what is left. The first broken rule (e.g. no
   seats) is shown in words and disables submit. `fleet.invalid_cabin` from the server is shown
   under the sliders; any other code at form level. A new order starts all Economy.
6. **Asynchronous orders and checks are polled.** After `202`, the aircraft is added as
   `PENDING_PAYMENT` with the server's price (or marked with `pendingCheck` after a check). Every
   aircraft that is `PENDING_PAYMENT` or has a `pendingCheck` is polled with
   `GET /api/fleet/aircraft/{id}` every 1.5 s, at most 30 s, then "Still processing" with
   **Check again**, exactly like ADR 0010. Aircraft found pending on load are polled too.
7. **Fleet card.** Registration (or "New aircraft" before the server names it), model, seats per
   class, status badge (word, not only colour), wear bar (`role="meter"`, "37% · Good condition";
   levels good < 50 ≤ showing wear < 80 ≤ too worn to fly < 100 = grounded), age band in words
   ("Young (band 2 of 5)"), and the assignment ("DXB → LHR · 4 rotations a week") or "Unassigned".
   Cancelled orders show their reason in words.
8. **Actions and why they are disabled.** Assign/Reassign, Unassign, Reconfigure cabin, Check A and
   Check D (with cost from the catalogue). A disabled action is linked with `aria-describedby` to a
   visible reason: no active route, too worn to fly (≥ 80 %), assigned (cabin), a check waiting for
   payment. Every action is disabled while a command on that aircraft is in flight. Checks are not
   disabled below 10 % wear: that threshold is not in the frozen contract, so the server's
   `fleet.check_not_needed` is shown instead. After a `409` the aircraft is re-read so the card
   shows the server's state; after `fleet.aircraft_not_found` it is removed.
9. **Assign dialog.** Route picker (current route preselected on reassign, otherwise the first active
   route) and a weekly rotations stepper (−, number input, +) clamped to 1..`maxWeeklyRotations`
   of the aircraft's model for that route, read from `GET /api/fleet/models?routeId=` (a second
   `useCatalogue` that loads only while the dialog is open). A model that does not fit, or fits
   zero rotations, cannot be submitted. Server rejections appear in the dialog.
10. **One place for words.** `model/messages.ts` has a sentence for every `fleet.*` code of the
    contract (a test checks all eleven), plus `network.unreachable`; unknown codes show the
    server's `detail`.
11. **Home.** `HomeDashboardV1` gains `fleet?: { aircraft, unassigned } | null` (optional, so a
    home-view without the field behaves as null). ActionDock's Fleet entry is an `IconLink` to
    `/fleet`; when `fleet` is not null it shows a caption ("3 · 1 idle", or "3") and the link's
    accessible name becomes "Fleet, 3 aircraft, 1 unassigned". `IconLink` gained optional
    `caption` / `description` props (additive).
12. **Dialogs and accessibility.** `Dialog` is a `role="dialog"` `aria-modal` panel: focus moves to
    its first control and back to the opener on close, Tab cycles inside, Esc and the backdrop
    close it (`<dialog>.showModal` is not used because jsdom lacks it). Every input has a label,
    hints and errors are linked, errors are `role="alert"`, progress is `role="status"`,
    `:focus-visible` everywhere. At ≤ 760 px the filters, model grid, slider rows and action rows
    stack. The look reuses our palette and card styles; nothing is taken from other games.

## Consequences

- When the fleet contract changes, update `fleetApi.ts` and `messages.ts` with the backend.
- The client wear levels (50 / 80 / 100 %) and haul bounds are display rules; if fleet-service
  changes the take-off limit, change `WEAR_NO_TAKEOFF`.
- Check costs and cabin limits on fleet cards need the catalogue; while it loads, Reconfigure is
  disabled with a reason and check buttons show no cost.
- A check that the wallet rejects simply ends with `pendingCheck` null and wear unchanged; the
  contract has no field saying a check failed, so the page cannot say why (raised as a contract
  question).
