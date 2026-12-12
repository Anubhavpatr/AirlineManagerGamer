# Decisions log: Agent 3 (frontend, branch feat/hubs-ui)

Choices made under the standing approval ("take the recommended option, log it"). Each entry:
question, options, chosen, why. The resulting design is in ADR 0016.

## 1. Where the round 4 brief lives

- **Question:** The task points to `docs/next/hubs-route-buying-brief.md` and
  `docs/next/feature-inventory.md`, but both files are at the repository root (commit 2cdc166),
  and the brief says "Copy this file to docs/next/".
- **Options:** (a) read them at the root and leave them alone; (b) copy them to `docs/next/`;
  (c) move them.
- **Chosen:** (a).
- **Why:** They were not created by this agent (no moving or deleting), and the task limits my docs
  to ADR 0016, ARCHITECTURE.md section 6 and these logs. Three agents copying the same files would
  only create merge conflicts. The integrator should copy them once.

## 2. Slice for hubs, audits and quotes

- **Options:** (a) grow `features/network`; (b) a new `features/hubs` slice importing the network
  api; (c) a `features/world` slice for the airport browser.
- **Chosen:** (a).
- **Why:** Hubs, audits and route prices are the Network context's (brief). The `AirportBrowser`
  is shared by the hubs page and the route flow; in one slice they share it without a cross-slice UI
  import (which ADR 0013 avoided). The task says to extend the existing network and world clients.

## 3. Typing the additive contract fields

- **Options:** (a) optional (`hubId?`, `grossCost?`, `discountPercent?` on routes; market fields on
  `Airport`; `hubs?` on Home); (b) required everywhere.
- **Chosen:** (a), plus `MarketAirport` with the market fields required for the country list.
- **Why:** Same rule as `fleet?` in ADR 0013: older services and existing fixtures (fleet tests)
  keep type-checking, and "missing" can mean "unknown", which the Home call to action needs.
  `runwayCategory` (served since ADR 0012 but never typed here) was added the same way.

## 4. How the Network page knows there is no hub

- **Options:** (a) `GET /api/network/hubs` (owning service); (b) Home's `hubs` via navigation state;
  (c) call `GET /api/home/me` from the network slice.
- **Chosen:** (a). "You need a hub first" shows only when the list loaded and has no ACTIVE hub.
- **Why:** Authoritative and per page; a failed read shows the normal links instead of a false
  claim. (b) breaks on deep links, (c) would make network depend on the home slice.

## 5. The old free-text form

- **Options:** (a) stop mounting `NewRouteForm` on `/network`, keep the files and move their tests;
  (b) keep it on the page; (c) delete it.
- **Chosen:** (a). Tests moved to `NewRouteForm.test.tsx` with a harness wired like the old page.
- **Why:** The server now rejects any origin that is not a hub, so the form would mostly fail.
  The files were not created by this agent, so they are not deleted (hard rule); the integrator can.

## 6. Prices in the airport table

- **Options:** (a) one server quote per row when a country opens, at most 4 in flight; (b) prices
  only in the detail panel; (c) compute from the brief's formulas.
- **Chosen:** (a). Rows that are disabled anyway are not quoted.
- **Why:** The brief puts the price in the table; (c) is forbidden ("never compute prices in the
  browser"). A country has about 4 airports on average; the cap keeps the busiest ones polite. A batch
  quote endpoint would be better (contract question).

## 7. Distance and the 100 km rule

- **Options:** (a) the route quote's `distanceKm`, and `network.too_close` from the quote;
  (b) a client great-circle distance (needs the hub's coordinates, which `Hub` lacks).
- **Chosen:** (a). Hub mode has no distance column and no distance sort (no reference airport).
- **Why:** Server-authoritative, no geometry duplicated, no extra airport read. A row is enabled
  until its quote says it is too close; the server's `network.too_close` on POST is the backstop.

## 8. Showing the audit fee before paying

- **Question:** The task says "Audit this route" shows its cost before paying, but the frozen
  contract has no audit price before `POST /audits` (only the `202`'s `cost`).
- **Options:** (a) a confirm step showing the last audit's cost for this pair when there is one,
  otherwise "the fee depends on LHR's traffic", and the server's `cost` from the `202` while the
  audit is `PENDING_PAYMENT`; (b) compute `10,000 × stars` in the browser; (c) change the contract.
- **Chosen:** (a).
- **Why:** (b) breaks the no-pricing rule and drifts when the config changes; (c) is not mine to
  do alone. Raised as a contract question (`auditCost` on the route quote).

## 9. One path for the first hub

- **Options:** (a) `/hubs` opens the browser at once when the player has no hub; (b) a separate
  `/hubs/new`.
- **Chosen:** (a). Both calls to action link to `/hubs`.
- **Why:** One page, one guard, and the task lists only `/hubs` and `/network/new`.

## 10. Polling a pending hub

- **Chosen:** re-read `GET /api/network/hubs` with the generic `pollUntil` (1.5 s, 30 s, then
  "Still processing" and Check again), because there is no `GET /hubs/{id}`.
- **Why:** Same behaviour as routes and aircraft; a hub purchase is rare, so reading the list is cheap.

## 11. Destinations already flown

- **Options:** (a) disable them in route mode with "You already fly LHR – MAN"; (b) let the server
  answer `network.route_exists`.
- **Chosen:** (a), from `GET /api/network/routes` (ACTIVE or PENDING_PAYMENT, either direction),
  with the server's code still mapped.
- **Why:** Same reason as the disabled own-hub row: explain before the player tries.

## 12. Cancelled hubs in hub mode

- **Chosen:** a hub purchase that was CANCELLED does not count as owned: the airport can be chosen
  again, and an account whose only hubs are cancelled sees the "first hub" wording.
- **Why:** The purchase failed; the brief's "one hub per airport" concerns hubs that exist.

## 13. Home after opening a route from `/network/new`

- **Options:** (a) no route expectation (Home shows what the read model has); (b) hand one over
  like ADR 0010.
- **Chosen:** (a).
- **Why:** The flow ends on "See your routes" (`/network`), not Home. The lag is under a second and
  the globe catches up on the next load. Recorded in ADR 0016's consequences.

## 14. Polling tests

- **Chosen:** page tests use `vi.useFakeTimers({ shouldAdvanceTime: true })` and the real 1.5 s /
  30 s tuning, advancing time with `advanceTimersByTimeAsync`; `pollUntil` has pure fake-timer tests.
- **Why:** The task asks for fake timers. `shouldAdvanceTime` keeps Testing Library's `findBy`
  working.

## 15. Visual check in a browser

- **Chosen:** not done. No docker (task rule), and the round 4 backends do not exist on this branch.
- **Why:** Safest option. Behaviour is covered by Testing Library tests; the integrator should look
  at `/hubs` and `/network/new` at desktop and mobile width in the end-to-end smoke test.

## 16. `npm audit` notice after `npm ci`

- **Chosen:** left as is. The dependencies did not change in this round.
- **Why:** Changing dependency versions is outside the task.
