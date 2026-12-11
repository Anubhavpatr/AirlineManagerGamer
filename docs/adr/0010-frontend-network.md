# ADR 0010: Frontend Network page and route globe

- Status: accepted
- Date: 2026-12-11
- Builds on: ADR 0007 (frontend routing), the network-service brief (phase 5b, "HTTP API" and
  "Projection into home-view")

## Purpose

The player opens and closes **Routes** from the web app. The page talks to network-service
(`/api/network/routes`) and to world-service for airports (`/api/world/airports`). Home shows
active routes on the globe from the Home read model (`routes` in `GET /api/home/me`). No backend
changes; the frontend was built against the frozen contract while network-service was being written.

## Decisions

1. **`features/network` slice, same shape as Profile.**
   - `api/networkApi.ts`: `openRoute` (`POST`, 202 `{routeId, status, cost}`), `listRoutes`,
     `getRoute`, `closeRoute` (`DELETE`, 204). Types `RouteView`, `RouteStatus`, `CancelReason`
     mirror the contract; error codes are in `NETWORK_ERRORS`. `httpClient` now accepts `DELETE`.
   - `api/worldApi.ts`: `searchAirports(q)`, `getAirport(iata)`; `Airport` mirrors world-service's
     `AirportResponse` (ADR 0005). It lives in the network slice because only Network uses it today;
     move it to its own slice when a second feature needs airports.
   - `model/`: `pollRoute` (pure), `useNetwork` (load, open, poll, close), `useAirportSearch`
     (debounced search), `messages` (codes and cancel reasons in plain words).
   - `ui/`: `NetworkPage` owns every hook. `NewRouteForm`, `AirportPicker` and `RouteList` only get
     props and never fetch.
2. **Route `/network`** in `shared/routing/paths.ts`, behind the existing auth guard in `App`.
   Home's ActionDock has an enabled **Network** entry, a real link (`shared/ui/IconLink`); the other
   entries stay disabled.
3. **Opening is asynchronous.** After the `202`, the route is added to the list as
   `PENDING_PAYMENT` with the server's `cost`, and `GET /api/network/routes/{id}` is polled every
   1.5 s until `ACTIVE` or `CANCELLED`. After 30 s polling stops and the card says "Still
   processing" with a **Check again** button (the server's own payment timeout is minutes, so the
   route will still settle). Pending routes found when the page loads are polled the same way. A
   failed read does not stop polling; leaving the page does.
4. **No pricing in the browser.** The cost appears only once the server has named it (the `202`
   and the list). Without a quote endpoint there is no estimate before sending; the form says the
   cost is set by the server.
5. **Airport pickers are ARIA 1.2 comboboxes.** Typing (≥ 2 characters, 250 ms debounce) searches
   the world API; answers to an outdated query are dropped. Options show IATA, name, city and
   country. ↑/↓ move, Enter picks (without submitting), Esc closes. The airport picked on the other
   side is shown but `aria-disabled` ("already the origin"), so the same airport cannot be picked
   twice; the form also validates it before sending, and the server's `network.same_airport` is
   shown under the destination field.
6. **Errors in plain words.** `network.same_airport`, `network.airport_not_found`,
   `network.route_exists`, `network.route_not_active`, `network.route_not_found` and
   `network.unreachable` have their own sentences; other codes show the server's `detail`. Cancel
   reasons: `wallet.insufficient_funds` → "Not enough cash to pay the opening cost.",
   `network.payment_timeout` → "The payment was not confirmed in time."
7. **Closing asks first.** Close (ACTIVE routes only) turns into "Yes, close it / Keep route" and
   states that the opening cost is not refunded. On `204` the card shows `CLOSED`. On
   `network.route_not_active` or `network.route_not_found` the message is shown and the route is
   re-read, so the card shows the server's status.
8. **Home stays honest after a change.** The Home read model lags a route change by under a second.
   The Network page tracks what changed during the visit (routes that became `ACTIVE`, routes
   closed). "Back to Home" hands this to `App`, which passes it to Home as a `RouteExpectation`
   in navigation state (same pattern as ADR 0007's optimistic profile). `useHomeDashboard` reuses
   `loadWhenReady` with a new `isFresh` check and reloads (10 × 300 ms) until the dashboard
   shows those routes and no longer shows the closed ones; if it never does, the latest dashboard is
   shown as is. Nothing is faked: Home only shows what the read model returns.
9. **RouteGlobe.** Geometry moved to the pure `globeGeometry.ts`. The globe turns to face the mean
   direction of the network's airports (default view without routes; centre latitude capped at
   ±55°). Routes are great-circle arcs, slightly raised in the middle, clipped at the horizon, so a
   route with one end on the far side runs to the edge instead of vanishing. Each airport is drawn
   once as a dot with its IATA code. The SVG's accessible name lists the routes ("2 routes: DXB to
   LHR, …").
10. **Accessibility and layout.** Labelled inputs, hints and errors linked with `aria-describedby`,
    errors announced (`role="alert"`), progress as `role="status"`, focus to the page heading on
    open and to the first invalid field on a rejected submit, `:focus-visible` everywhere. The
    pickers stack on narrow screens. The spinner stops under `prefers-reduced-motion`.

## Consequences

- When the network contract changes, update `networkApi.ts` (and `messages.ts` for new codes or
  cancel reasons) together with the backend.
- A browser Back from Network to Home carries no expectation; Home then shows whatever the read
  model has at that moment. Only the in-page "Back to Home" link waits for changes.
- Polling is per route and per open page; with many simultaneously pending routes this is one
  request per route every 1.5 s for at most 30 s. A push channel would replace it later.
