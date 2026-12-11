# DONE: Agent 3, frontend hubs, airport browser, audits and route quotes (branch feat/hubs-ui)

## Status

`cd frontend/web && npm ci && npm test && npm run build` passes: 33 test files, 250 tests, plus
`tsc -b` and the Vite build. Fetch is mocked in every test, and polling tests use fake timers. No
docker, no backend, gateway, compose, Gradle or CI file was touched. Nothing was pushed.

## Commits (oldest first)

1. `docs(adr): 0016 frontend hubs, airport browser, audits and route quotes`
2. `feat(web): typed clients for world markets, hubs, route quotes and audits`
3. `feat(web): hubs page, airport browser and route flow with audits and quotes`
4. `test(web): airport browser, route flow, hubs page, first-hub call to action and guards`
5. `docs: frontend tree for hubs and route flow (ARCHITECTURE section 6); ADR 0016 matches the build`
6. `docs(decisions): agent-hubsui log`
7. this report

## Files changed

- **Docs:** `docs/adr/0016-frontend-hubs-and-airport-browser.md` (new), `ARCHITECTURE.md`
  (section 6 frontend tree only), `docs/decisions/agent-hubsui.md`, this file.
- **API (additive):** `features/network/api/networkApi.ts` (`quoteRoute`, `listHubs`, `quoteHub`,
  `buyHub`, `requestAudit`, `listAudits`, `getAudit`, new types and error codes; optional
  `hubId`/`grossCost`/`discountPercent` on routes), `features/network/api/worldApi.ts`
  (`listContinents`, `listCountries`, `listCountryAirports`, `Continent`, `Country`,
  `MarketAirport`, optional market fields on `Airport`), `features/home/api/homeApi.ts`
  (`hubs?: HomeHub[]`).
- **Model (new):** `pollUntil`, `market` (row availability, sorting), `useAirportBrowser`,
  `useQuotes`, `useHubs`, `useAudit`, `useRouteOpening`, `useRouteList`. `messages.ts` covers the
  new codes and words a cancel reason for what was being paid.
- **UI (new):** `AirportBrowser`, `NewRoutePage`, `RouteDetailPanel`, `AuditPanel`,
  `OpenRoutePanel`, `HubsPage`, `HubList`, `BuyHubPanel`, `NeedHubNotice`, `TrafficStars`,
  `home/ui/FirstHubCallToAction`.
- **UI (changed):** `NetworkPage` (old form replaced by "Open a new route" and "Your hubs" links, or
  "You need a hub first"; the route list and close flow are unchanged), `RouteList` (empty-state
  text), `HomePage` (call to action), `ActionDock` (Hubs link), `App` (`/network/new`, `/hubs`),
  `paths.ts`, `format.ts` (`formatCompact`), `styles.css` (one appended block plus mobile rules).
- **Tests:** new `networkApi.hubs.test.ts`, `market`, `pollUntil`, `messages`, `useQuotes`,
  `AirportBrowser`, `NewRoutePage`, `HubsPage`, `NewRouteForm` (moved out of `NetworkPage.test`).
  Extended: `worldApi.test.ts`, `NetworkPage.test.tsx`, `HomePage.test.tsx`, `App.test.tsx`.
  Shared test data is in `features/network/testing/fixtures.ts`.

## Decisions (details in agent-hubsui.md)

- The brief and the inventory sit at the **repo root**, not `docs/next/`. I read them there and did
  not copy or move them.
- Hubs, audits and quotes stay in the `features/network` slice. One `AirportBrowser` serves hub mode
  and route mode.
- Additive contract fields are optional in TypeScript. A missing Home `hubs` means "unknown" and
  shows no call to action.
- The Network page reads `GET /api/network/hubs` itself to decide "You need a hub first".
- The browser never computes a price or a distance. It fetches one server quote per table row (at
  most 4 in flight). The 100 km rule comes from the quote (`distanceKm < 100` or
  `network.too_close`). Hub mode has no distance column, because there is no reference airport.
- The audit fee has no contract field before the request. The confirm step shows the last audit's
  cost for the pair when there is one, and otherwise says the fee depends on traffic. The server's
  `cost` is shown while the audit is `PENDING_PAYMENT`.
- `NewRouteForm`, `AirportPicker` and `useAirportSearch` are no longer mounted. They are kept
  because the hard rules forbid deleting files I did not create, and their tests moved.
- Polling everywhere is 1.5 s, then "Still processing" with **Check again** after 30 s. A pending
  hub is polled through the list, because there is no `GET /hubs/{id}`.

## Contract questions (not changed, raised here)

1. **Audit fee before paying.** Add `auditCost` to `GET /routes/quote` (or add
   `GET /audits/quote?from=&to=`), so the confirm step can name the exact fee.
2. **Batch quotes.** Add `GET /routes/quote?from=DXB&to=LHR,LGW,…` and the same for hubs, to
   replace one request per table row.
3. **`GET /hubs/{id}`** would let a pending hub be polled without reading the whole list.
4. **Quote for a pair that is already flown.** The frontend skips those rows. The brief does not
   say whether the quote answers `network.route_exists` or still returns a price.
5. **`runwayCategory` in the country airport list.** The frontend expects it, as served on
   `AirportResponse` since ADR 0012. If `/countries/{c}/airports` uses a different shape, the
   Runway column shows "Cat. undefined".
6. **Home `airline.hubIata`** in the v1 contract now overlaps with `hubs`. The frontend does not
   use it.

## What Agent 4 must watch when merging

- Compare these field names with Agents 1 and 2 one by one: `Hub` (all 16 fields), `HubQuote
  {iata, price, free, hubsOwned}`, `HubAccepted {hubId, status, price}`, `RouteQuote {from, to,
  distanceKm, grossPrice, discountPercent, price, routesOpenedAtHub, nextDiscountPercent}`,
  `Audit`/`AuditResult` (the brief's names), `Continent {code, name, countries, airports}`,
  `Country {code, name, continent, airports}`, the airport market fields, and Home
  `hubs [{hubId, iata, latitude, longitude}]`.
- `/api/network/routes/quote` and `/api/network/hubs/quote` must not be matched by `/{id}` routes
  on the backend, so check the Spring mappings. The gateway already proxies `/api/network/**` and
  `/api/world/**`.
- Expect possible textual conflicts in **ARCHITECTURE.md**. I edited only the section 6 frontend
  tree, while the other agents edit sections 3 and 7 and the context table.
- Copy `hubs-route-buying-brief.md` and `feature-inventory.md` into `docs/next/` once (see
  decision 1).
- `NewRouteForm.tsx`, `AirportPicker.tsx`, `useAirportSearch.ts` and their tests are unused in the
  app and can be deleted when convenient.
- Smoke test in a browser (not done here, because docker is not allowed). Cover the first hub from
  Home's call to action, then `/network/new`: browse, audit, open. Check `/hubs` "Buy another hub",
  and check both pages at about 375 px wide, where the airport table becomes stacked cards.
- `npm ci` prints an `npm audit` notice. That notice existed before this branch, and no dependency
  changed.
