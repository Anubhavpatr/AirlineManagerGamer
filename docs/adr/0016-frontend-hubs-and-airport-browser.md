# ADR 0016: Frontend hubs, airport browser, audits and subsidised route prices

- Status: accepted
- Date: 2026-12-12
- Builds on: ADR 0007 (frontend routing), ADR 0010 (frontend network), ADR 0013 (frontend fleet),
  the round 4 brief `hubs-route-buying-brief.md` ("Frozen contract" and "Frontend experience");
  the backend halves are ADR 0014 (world data, Home hubs) and ADR 0015 (network hubs, audits,
  pricing).

## Purpose

Routes now start at a **Hub** the player owns. The web app lets the player choose a first hub
(free), buy more hubs, browse the world by continent, country and airport, pay for an **Audit** of
a destination, and open a route at the **Route quote** the server names (net price after the
**Discount**, with the **Gross price** for comparison). No backend changes; the frontend is built
against the frozen contract while the services are being written, with `fetch` mocked in tests.

## Decisions

1. **Hubs, audits and quotes stay in `features/network`.** Hubs, audits and route prices are the
   Network context's (brief, "Bounded contexts"), so the slice grows instead of a new one:
   - `api/networkApi.ts` gains (additively) `listHubs`, `quoteHub`, `buyHub`, `quoteRoute`,
     `requestAudit`, `listAudits(from, to)`, `getAudit`; types `Hub`, `HubQuote`, `HubAccepted`,
     `RouteQuote`, `Audit`, `AuditResult`, `AuditAccepted`; the new error codes in
     `NETWORK_ERRORS`. `RouteView` gains `hubId`, `grossCost`, `discountPercent` and
     `OpenRouteAccepted` gains `grossCost`, `discountPercent`, all **optional** in TypeScript so a
     network-service from before round 4 (and existing fixtures) still type-check.
   - `api/worldApi.ts` gains `listContinents`, `listCountries(continent)`,
     `listCountryAirports(country)` and types `Continent`, `ContinentCode`, `Country`,
     `MarketAirport`. `Airport` gains the market fields as optional (search and get return them once
     world-service is deployed); `MarketAirport` is `Airport` with them required, which is what the
     country list returns.
   - Fleet keeps importing only `networkApi`; nothing it uses changed shape.
2. **Pages and paths.** `/hubs` (Hubs page) and `/network/new` (route flow) are added to
   `shared/routing/paths.ts` and sit behind the existing auth guard in `App`. Home's dock gets a
   **Hubs** link; the Network page links to `/hubs` and to `/network/new`.
3. **First hub.** `HomeDashboardV1.hubs?: HomeHub[]` is optional. An **empty array** shows the call
   to action "Choose your first hub (free)" linking to `/hubs`; a **missing** field means
   "unknown" (home-view before ADR 0014) and shows nothing. The Network page reads
   `GET /api/network/hubs` itself (the owning service, not the read model): with no ACTIVE hub it
   shows "You need a hub first" with the same link instead of the "Open a new route" link. If the
   hub list cannot be read, neither message is shown and the route list still works.
4. **The old free-text form is retired.** The server now rejects an origin that is not a hub, so the
   Network page no longer mounts `NewRouteForm`; the route list and the close flow are unchanged.
   `NewRouteForm`, `AirportPicker` and `useAirportSearch` stay in the tree (they were not created in
   this round, so they are not deleted here) with their tests moved to `NewRouteForm.test.tsx`; the
   integrator may remove them.
5. **One `AirportBrowser` widget, two modes.** Props only, no fetching. Step 1: continents with
   country and airport counts. Step 2: the continent's countries with airport counts. Step 3: the
   country's airports as a table: name and IATA, city, yearly passengers with **Traffic stars**
   (★ glyphs, plus "3 of 5" text for screen readers), runway category, distance from the chosen hub,
   **Tax per flight**, and the price column (route mode: net price with a "−NN %" badge; hub mode:
   the **Hub price**, or "Free"). Sort by passengers (default) or distance (route mode only; hub
   mode has no reference airport). Breadcrumbs ("World › Europe › France") go back a step; each step
   moves focus to its heading. Rows are disabled, with the reason as visible text linked by
   `aria-describedby`, when the airport is the hub itself, is closer than 100 km, is already one of
   the player's hubs (hub mode), or already has a route from this hub (route mode). The data and
   level live in `model/useAirportBrowser`; prices in `model/useQuotes`.
6. **No pricing, distance or category arithmetic in the browser.** Every number shown is the
   server's: prices from `GET /api/network/hubs/quote` and `GET /api/network/routes/quote` (one per
   airport row, fetched when a country opens, at most 4 at a time; rows that are disabled anyway
   are not quoted: the hub itself and destinations already flown in route mode, the player's own
   hubs in hub mode), distances from the route quote's `distanceKm`.
   "Closer than 100 km" comes from the quote (`distanceKm < 100` or `network.too_close`), so a row is
   enabled until its quote says otherwise, and the server's `network.too_close` stays the backstop.
   Rows whose quote is still loading show "…" and sort last by distance. The only derived values are
   display ones: the accepted aircraft categories `1..runwayCategory` (frozen contract) and star
   glyphs from `trafficStars`.
7. **Route flow `/network/new`.** Loads the player's hubs (ACTIVE ones only; a hub picker appears
   when there is more than one, otherwise "From your hub DXB"), the routes (to disable pairs already
   flown), then the browser. Choosing a destination opens a detail panel: the airport facts, the
   quote, the audit section and the open-route section.
   - **Audit.** Past audits of the pair are read with `GET /api/network/audits?from=&to=`; the
     newest COMPLETED one is shown with its date. "Audit this route" asks for confirmation first.
     The contract has no audit price before the request, so the confirmation shows the cost of the
     last audit of this pair when there is one and otherwise says the fee depends on the
     destination's traffic; after the `202` the server's `cost` is shown while the audit is
     `PENDING_PAYMENT` ("Paying 30,000 cash…"). The audit is polled with `GET /audits/{id}` (1.5 s,
     30 s, then "Still processing" with **Check again**, as in ADR 0010). The result shows traffic
     stars, tax per flight, route category, distance and weekly demand per class (each way).
   - **Open route.** Shows the net price, the gross price struck through (`<s>` with "was" for
     screen readers), the discount percent and the note "Subsidies shrink with every route you open
     at DXB. The next route from this hub gets N % off." (`nextDiscountPercent`); at 0 % it suggests
     buying another hub. A confirm step precedes `POST /routes`. After the `202` the route is polled
     with the existing `pollRoute`; if the charged `cost` differs from the quote (a race the brief
     allows), the page says so. Success links to the route list and offers another destination.
8. **Hubs page `/hubs`.** Lists hubs: airport and IATA, city and country, status badge (and the
   cancel reason in words), yearly passengers, accepted categories ("1–4"), tax per flight, active
   routes, total route km, and the price paid ("Free" for the first). With no hubs it opens the
   browser in hub mode at once under "Choose your first hub (free)"; otherwise **Buy another hub**
   opens it. Choosing an airport shows a confirm panel with the quote's price; `POST /hubs` answers
   `ACTIVE` at once for a free hub, otherwise the list is polled (no `GET /hubs/{id}` exists) until
   that hub is ACTIVE or CANCELLED, with the same 1.5 s / 30 s rule.
9. **Errors in one place.** `model/messages.ts` maps every network code (old and new:
   `network.hub_required`, `network.too_close`, `network.hub_exists`, `network.hub_not_found`,
   `network.audit_not_found`) and the world codes `world.continent_not_found`,
   `world.country_not_found` to sentences; unknown codes show the server's `detail`. Cancel reasons
   are worded for what was being paid (opening cost, hub price, audit fee).
10. **Polling helper.** A generic `pollUntil(read, isSettled, options)` backs audits and hubs;
    `pollRoute` keeps its signature for existing callers.
11. **Look and accessibility.** Our palette and card styles; stars in the accent colour. Lists of
    continents and countries are buttons; the airport table has `aria-sort` on sortable columns and
    a labelled sort select; disabled rows keep their reason visible; every action is a real button
    or link, `:focus-visible` everywhere, status as `role="status"`, errors as `role="alert"`. At
    ≤ 760 px the table rows become stacked cards with a label per cell. The detail panel always
    follows the browser (focus moves to its heading when a destination is chosen).

## Consequences

- When the hubs, audits or quote contract changes, update `networkApi.ts` and `messages.ts`
  together with network-service; when the market data changes, update `worldApi.ts`.
- A country with many airports costs one quote request per airport when it opens (capped at four
  in flight). A batch quote endpoint (`?to=A,B,C`) would remove this; raised as a contract question.
- The audit fee is not known before the request (no quote field); raised as a contract question
  (`auditCost` on the route quote would let the confirmation show it).
- Home does not wait for a route opened from `/network/new` (no route expectation is handed over);
  the read model lags under a second and the globe catches up on the next load.
