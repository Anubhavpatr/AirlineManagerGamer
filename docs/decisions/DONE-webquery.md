# DONE: Agent 3, frontend data layer: zod at the HTTP boundary, TanStack React Query (branch feature/frontend-react-query)

## Status

`cd frontend/web ; npm ci ; npm test ; npm run build` passes: 39 test files, 319 tests (baseline 33
files, 250 tests), `tsc -b` and the Vite build (JS bundle 421 kB, 127 kB gzip). `npm audit --omit=dev`:
0 vulnerabilities. No backend, migration, ADR 0018/0019, gateway, compose or CI file was touched;
`ARCHITECTURE.md` changed in section 6 only. No docker was run. Nothing was pushed. Every decision
is in `docs/decisions/agent-webquery.md`.

## What changed, per feature

| Feature | zod schemas (types via `z.infer`) | Reads | Writes (invalidation) | Polling | Removed |
|---|---|---|---|---|---|
| shared | n/a | one `QueryClient` + provider in `main.tsx`; `httpGet/httpPost/httpPut/httpDelete` parse every body; `ApiContractError` | `App` clears the cache on log in / out | `usePollUntilSettled` (`refetchInterval` + stop condition + timeout) | `request<T>` |
| auth | `AuthResponse` | none | `useAuthentication` mutation (nothing cached) | none | the `try/catch` state in `AuthPage` |
| profile | `PlayerProfile` | `useQuery(profileKeys.me())`, retries `player.not_found` | save: cache gets the server's copy; `homeKeys.all` | none | the load loop in `useProfile` |
| home | `HomeDashboardV1` (+ `HomeFleet`, `HomeHub`) | `useQuery(homeKeys.dashboard())` | none (others invalidate it) | `retry` while `home.not_ready`, `refetchInterval` while partial / not meeting the route expectation | `loadWhenReady` (+ test) |
| network routes | `RouteView`, `OpenRouteAccepted` | `networkKeys.routes.list()` shared by `useNetwork`, `useRouteList`, Fleet's `useActiveRoutes` | open, close: list stale; `homeKeys.all`; hubs list on close | pending route → `GET /routes/{id}` until ACTIVE / CANCELLED | `pollRoute` (+ test) |
| quotes | `RouteQuote`, `HubQuote` | one query per airport (`useQueries`), 60 s, 4 in flight, `too_close` cached as data | `invalidate()` resets quote queries | none | the hand-made cache and worker pool |
| audits | `Audit`, `AuditResult`, `AuditAccepted` | `networkKeys.audits.list(from, to)` | request: pending audit into the list; `homeKeys.all` | newest audit until COMPLETED / CANCELLED; one read for one accepted as settled | `pollUntil` (+ test) |
| hubs | `Hub`, `HubAccepted` | `networkKeys.hubs.list()` | buy: guess into the list; `homeKeys.all`; list re-read when ACTIVE at once | pending hub → `listHubs().find(id)` until settled | the poll loop in `useHubs` |
| airport browser | `Continent`, `Country`, `Airport`, `MarketAirport` | one query per step, `staleTime` Infinity (app-wide cache); debounced search query | none | none | the per-page `Map` caches |
| fleet | `AircraftModel`, `Aircraft` (+ `CabinLayout`, `Assignment`), `BuyAircraftAccepted`, `CheckAccepted` | `fleetKeys.aircraft.list()`, `fleetKeys.models(routeId)` | buy, cabin, assign, unassign, check: cache gets the answer; list stale; `homeKeys.all`; `busy` from `useMutationState` | aircraft waiting for payment → `GET /aircraft/{id}` until paid | `pollAircraft` (+ test) |

Every hook keeps its public shape, so no widget or page changed apart from the `PollTuning` import
(three network pages, `FleetPage`) and `AuthPage` (mutation instead of local state).

## Tests

- All tests render through `shared/testing/render.tsx` (fresh QueryClient per test, retries off);
  `shared/testing/setup.ts` makes React Query notify by microtask so fake-timer ticks see the state
  at that instant.
- New: `httpClient` (contract error, logging, verbs), `queryClient` (retry rule, back-off),
  `usePollUntilSettled` (first read, null / failed reads, stop condition, timeout + recheck, unmount,
  re-entry, settled seed), schema tests with a valid and an invalid sample for every response
  (`authApi.test`, `profileApi.test`, `useHomeDashboard.test`, `network/api/schemas.test`,
  `fleet/api/schemas.test`), hook tests for invalidation after mutations (profile, routes, hubs,
  audits, fleet) and for each polling stop condition with fake timers (home, routes, hubs, audits,
  aircraft), `useHubs.test`, `useAudit.test`, `useAirportBrowser.test`, `AuthPage.test`, App "cache
  cleared on log out".
- Existing component behaviour tests are unchanged apart from (a) the render helper, (b) six
  `expect(api).toHaveBeenCalledWith(...)` right after a click that became `await waitFor(...)`
  (a mutation calls the api a microtask later), (c) one incomplete sample in `fleetApi.test.ts`
  that the new schema rightly rejected.

## Behaviour differences (on purpose, logged)

- Coming back to a page shows the cached data at once and re-reads in the background, instead of a
  loading line on every visit (Home still waits when a route expectation or a partial dashboard is
  involved). World reference data and quotes are shared across pages.
- Reads that fail with a network error or a 5xx are retried twice with back-off before the error
  shows (the brief's client defaults); 4xx are never retried.
- A body that does not match its contract shows "The server sent an unexpected response. Please try
  again later." and is logged, where it used to flow into the UI unchecked.

## Not migrated, and why

- **Request bodies** (`OpenRouteRequest`, `UpdateProfileRequest`, `BuyAircraftRequest`,
  `AssignRequest`) stay hand-written interfaces: they are sent, not received, so there is nothing
  to parse at the boundary; the client-side form rules (`profileRules`, `cabinRules`) keep
  validating them.
- **The session** (`shared/auth/session.ts`, `sessionStorage`) is client state, not server state:
  not in React Query.
- **`useAirportSearch`** was migrated even though only the retired free-text form
  (`NewRouteForm`, not mounted) uses it, so no feature keeps its own fetch.
- **No React Query devtools:** a dependency with no product change.
- **Nothing is left on the old path:** no `useEffect` fetch, no polling loop, no unvalidated
  response anywhere in `src`.
