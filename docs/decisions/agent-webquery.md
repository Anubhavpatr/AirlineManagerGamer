# Decisions log: Agent 3 (frontend data layer, branch feature/frontend-react-query)

Choices made under the standing approval ("take the recommended option, log it"). Each entry:
question, options, chosen, why. Scope: `docs/next/multi-instance-hardening-brief.md`, section
"Frontend": all server state through TanStack React Query, every response parsed with zod at the
HTTP boundary, no visual change, no new screens or endpoints, no backend change.

## 1. Inventory before the migration (step 1)

Baseline: `npm test` 33 files, 250 tests green. Neither `zod` nor `@tanstack/react-query` was a
dependency; every feature called `shared/api/httpClient.request<T>()` and trusted the cast.

| Feature | Api module (responses) | zod? | React Query? | Custom fetch / polling hook |
|---|---|---|---|---|
| auth | `authApi.ts`: `AuthResponse` (login, register) | no | no | none: `AuthPage` calls the api in a submit handler |
| profile | `profileApi.ts`: `PlayerProfile` (GET me, PUT profile) | no | no | `useProfile` (own load loop retrying `player.not_found`, own save state) |
| home / dashboard | `homeApi.ts`: `HomeDashboardV1` | no | no | `useHomeDashboard` + `loadWhenReady` (retry loop while `home.not_ready`, partial, or not meeting a route expectation) |
| network routes | `networkApi.ts`: `RouteView[]`, `RouteView`, `OpenRouteAccepted`, 204 close | no | no | `useNetwork` (list + one `pollRoute` per pending route), `useRouteList` (list once), `useRouteOpening` (open + `pollRoute`), polling helpers `pollRoute`, `pollUntil` |
| quotes | `networkApi.ts`: `RouteQuote`, `HubQuote` | no | no | `useQuotes` (own cache + 4-wide worker pool) |
| audits | `networkApi.ts`: `Audit[]`, `Audit`, `AuditAccepted` | no | no | `useAudit` (history load + `pollUntil(getAudit)`) |
| hubs | `networkApi.ts`: `Hub[]`, `HubAccepted` | no | no | `useHubs` (list + `pollUntil(listHubs().find)` per pending hub, one-shot re-read after a free hub) |
| airport browser | `worldApi.ts`: `Continent[]`, `Country[]`, `MarketAirport[]`, `Airport[]`, `Airport` | no | no | `useAirportBrowser` (own per-page cache), `useAirportSearch` (debounced search, retired form only) |
| fleet | `fleetApi.ts`: `AircraftModel[]`, `Aircraft[]`, `Aircraft`, `BuyAircraftAccepted`, `CheckAccepted`, 204 unassign | no | no | `useFleet` (list + one `pollAircraft` per aircraft waiting for payment), `useCatalogue`, `useActiveRoutes` (routes through the network api), polling helper `pollAircraft` |

Every hook above is replaced below; the table in `DONE-webquery.md` says what each became.

## 2. Library versions

- **Question:** Which versions of zod and React Query?
- **Options:** (a) latest majors, `zod@^4` and `@tanstack/react-query@^5`; (b) zod 3 for its
  larger body of examples.
- **Chosen:** (a) `zod@^4.6.7`, `@tanstack/react-query@^5.108.7` (runtime dependencies).
- **Why:** both support React 18 and TypeScript 5 strict; zod 4 has `z.prettifyError` for the console
  log of a contract mismatch. No devtools package: it would add a dependency for no product change.

## 3. HTTP boundary: one helper per verb, a schema on every read

- **Question:** How does a response get validated?
- **Options:** (a) `httpGet(path, schema)`, `httpPost(path, body, schema)`, `httpPut(path, body, schema)`,
  `httpDelete(path)` in `shared/api/httpClient.ts`, returning `z.output<schema>`; (b) keep
  `request<T>` and parse in each api function.
- **Chosen:** (a). The schema is a required argument, so an api function cannot forget it.
  `httpDelete` has none: both DELETE endpoints answer 204 and their body is ignored.
- **Why:** validation happens in exactly one place, before any caller sees the value.
  `request<T>` stayed as `@deprecated` while the features were migrated one commit at a time, and
  was deleted with the last one.

## 4. What a contract mismatch looks like

- **Question:** What happens when a 2xx body fails its schema (or is not JSON)?
- **Chosen:** `ApiContractError extends ApiError` with code `client.unexpected_response`, the HTTP
  status, the endpoint and zod's issues; the detail (what the player sees) is the one generic
  sentence "The server sent an unexpected response. Please try again later." The issues are
  logged with `console.error` (endpoint + `z.prettifyError`).
- **Why:** extending ApiError means every existing error path (alerts, `errorMessage` maps that
  fall back to `detail`, "Try again" buttons) shows it with no screen change, and the UI never
  gets half-parsed data with undefined fields. Never retried (see 5).

## 5. QueryClient defaults

- **Chosen:** `shared/query/queryClient.ts` `createQueryClient()`: queries retry only network errors
  (status 0) and 5xx, at most 2 times, back-off 1 s, 2 s, 4 s… capped at 8 s; never a 4xx, a contract
  mismatch or a non-ApiError (a bug); mutations never retry; `refetchOnWindowFocus: false`;
  default `staleTime` 0. `STALE_TIME` names the per-feature values: `live` 0 (home, routes,
  hubs, fleet, audits), `profile` 30 s, `quote` 60 s (reset by the mutations that change prices),
  `catalogue` 5 min, `reference` Infinity (world data). One client in `main.tsx`, one
  `QueryClientProvider` around the router.
- **Why window focus off:** before React Query no screen re-read on focus; turning it on would
  re-render forms (profile) and lists under the player's cursor, a visible change.
- **Per-query special retries** (`player.not_found`, `home.not_ready`) go through
  `useRetryRule`, which handles its own error and defers everything else to the client's
  default, so tests that switch retries off still see the feature's own retry.

## 6. The cache is cleared on log out and on log in

- **Chosen:** `App` calls `queryClient.clear()` in `logout` and before saving a new session.
- **Why:** the cache is per browser tab, not per player; without this, the next player to log in on
  the same tab would briefly see the previous player's dashboard. Test: "forgets every cached
  server answer on log out".

## 7. Polling rule

- **Question:** How do `pollRoute`, `pollUntil` and `pollAircraft` map onto React Query?
- **Options:** (a) one shared hook `usePollUntilSettled` (`shared/query`): one `useQueries` entry per
  id that waits, `refetchInterval` that returns false once a read made since polling started is
  settled or `timeoutMs` has passed; (b) `refetchInterval` on each list query; (c) keep the loops
  and call them from `queryFn`.
- **Chosen:** (a). Same tuning as before (`DEFAULT_POLL` 1.5 s / 30 s, moved to
  `shared/query/usePollUntilSettled.ts`): first read one interval after polling starts (the known
  copy is `initialData`, `staleTime: Infinity`), a failed read retries on the next interval
  (`retry: false`), `refetchIntervalInBackground: true` (the old loops did not pause on a hidden
  tab), "slow" ids keep their query but stop reading until `recheck`. An id that leaves the list
  (it settled) unmounts its query, which stops it; unmount stops everything.
- **Why not (b):** routes, audits and aircraft have their own GET; polling the whole list for each of
  them would change the request pattern the backend sees. Hubs have no GET by id, so their read is
  `listHubs().find(id)`, as before.
- **Why "settled since start":** an aircraft can wait again (a second check) after an earlier poll
  cached a settled answer; that old answer must not stop the new poll. Test: "polls again when an id
  comes back".

## 8. Test harness

- **Chosen:** `shared/testing/render.tsx`: `createTestQueryClient()` (the app's defaults, retries
  off), `renderWithClient`, `renderHookWithClient`, each with a fresh client per call;
  `shared/testing/setup.ts` (vitest `setupFiles`) sets React Query's notify scheduler to
  `queueMicrotask`.
- **Why the scheduler:** React Query batches observer notifications with `setTimeout(0)`; under fake
  timers that arrives one tick after the read, so `advanceTimersByTimeAsync(5000)` would not yet show
  the state at 5000 ms. Production keeps the default scheduler.

## 9. Where query keys live, and their shape

- **Chosen:** one `model/queryKeys.ts` per feature exporting `<feature>Keys`: `all` (the feature's
  root, for broad invalidation) and one factory per resource, e.g. `profileKeys.me()`,
  `homeKeys.dashboard()`, `networkKeys.routes.list()` / `.detail(id)` / `.quote(from, to)`.
  Arrays only, root first, then resource, then kind (`list`, `detail`, `quote`), then parameters.
- **Why:** a prefix (`["network", "routes"]`) invalidates everything about routes at once; a key
  is never typed twice. A feature that must invalidate another's data (profile saved → Home
  dashboard) imports that feature's `queryKeys`, as fleet already imported the network api.

## 10. Mutation functions are always wrapped

- **Chosen:** `mutationFn: (body) => api(body)`, never `mutationFn: api`.
- **Why:** React Query v5 calls `mutationFn(variables, context)`; passing the api function directly
  would hand it a second argument (and tests asserting `toHaveBeenCalledWith(body)` fail).

## 11. Profile

- **Chosen:** `useProfile` keeps its public shape (`state`, `saving`, `saveError`, `save`, `reload`)
  so `ProfilePage` is unchanged. Read: `useQuery(profileKeys.me())`, `staleTime` 30 s, retry
  `player.not_found` `attempts - 1` times every `delayMs` (as before), other errors by the client
  rule. Save: `useMutation`; on success the server's copy is written to `profileKeys.me()` and
  `homeKeys.all` is invalidated (the dashboard shows the display name). A "Try again" after an
  error shows "Loading…" while it refetches, as before.
- **Test change:** the mutation calls the api a microtask after the click, so one
  `expect(update).toHaveBeenCalledWith(...)` in `ProfilePage.test.tsx` became `await waitFor(...)`.

## 12. Home dashboard

- **Chosen:** `useHomeDashboard` keeps its shape (`status`, `dashboard` / `message`, `reload`).
  `useQuery(homeKeys.dashboard())`, `staleTime` 0 (it is a read model fed by events). The
  `loadWhenReady` loop is gone: `home.not_ready` is retried by the query's `retry` rule (every
  `delayMs`), a partial dashboard (player or wallet null) or one that does not yet meet the route
  expectation is re-read through `refetchInterval`, which returns false once the dashboard is
  complete and fresh (the stop condition) or after `attempts` reads. Same tuning as before:
  20 × 500 ms, or 10 × 300 ms while waiting for a route change. Until then the page shows
  "Preparing your airline…", and after the last read the latest dashboard as is, exactly as before.
- **`loadWhenReady.ts` deleted** (with its test): nothing imports it; its cases moved to
  `useHomeDashboard.test.ts` (fake timers, including the stop condition).
- **One behaviour difference, on purpose:** coming back to Home shows the cached dashboard at once
  while it re-reads in the background, instead of "Preparing your airline…" every time. With a
  route expectation, or a partial cached dashboard, the page still waits (loading) until fresh.
- **Who invalidates `homeKeys.all`:** profile save, route open and close, hub purchase, aircraft
  purchase, assignment and unassignment (everything the dashboard shows). `App`'s "close a route
  and Home waits until it is gone" test still sees exactly 3 reads.

## 13. Network api module: one schema per response, written in one go

- **Chosen:** `networkApi.ts` and `worldApi.ts` got every schema in the routes commit (routes, quotes,
  hubs, audits, world), the hooks then moved one commit at a time. Types are `z.infer` of the
  schemas; the hand-written interfaces are gone. Request bodies (`OpenRouteRequest`) stay plain
  interfaces: they are not parsed.
- **`cancelReason` is `z.string().nullable()`**, not an enum: the messages already fall back to a
  generic sentence for unknown reasons, so a new reason from the backend must not turn a whole list
  into a contract error. `CancelReason` stays as the union of reasons the client has words for.
- **Statuses are enums** (`RouteStatus`, `HubStatus`, `AuditStatus`, `ContinentCode`): a new status
  needs new UI (labels, polling rule), so it is a contract change and fails loudly.
- **Instants stay `z.string()`**, not `z.iso.datetime()`: the client only sorts and displays them,
  and a stricter format check could reject a valid Java `Instant` with nanoseconds.
- **Round 4 additive fields stay `.optional()`**, as the old interfaces had them.
- **`MarketAirportSchema = AirportSchema.required({...})`**: the old `Required<Pick<...>>` type, now
  enforced at runtime for `/countries/{c}/airports`.

## 14. Routes

- **Chosen:** `useNetwork`, `useRouteList`, `useRouteOpening` keep their public shapes, so
  `NetworkPage`, `NewRoutePage` and their widgets are unchanged. All three share one cache entry,
  `networkKeys.routes.list()` (`staleTime` 0). Pending routes are polled with
  `usePollUntilSettled` on `networkKeys.routes.detail(id)`, each read written into the list
  (`setQueryData`). Close is a `useMutation` with `mutationKey: networkMutations.closeRoute`;
  `closing` is derived with `useMutationState` (pending closes), not kept by hand.
- **Invalidation after a write:** the hooks already hold the server's answer (the 202 body, the
  polled route, the 204 of a close), so they write it into the list with `setQueryData` and
  invalidate the list with `refetchType: "none"` (stale: the next mount re-reads, nothing re-reads
  under the player now). Keys whose server state changed but whose answer we do not hold are
  invalidated normally: `homeKeys.all` (open, close, a route turning ACTIVE) and the hubs list
  (route counts, on close).
- **Why not re-read the list at once:** right after a 202 the new route may not be in the list yet
  (the old hub code guards against exactly that); re-reading would make the optimistic row blink
  out. The old hooks never re-read the list after a command either, and the tests that pin this
  behaviour (`useNetwork.test.ts`) stay unchanged.
- **`useRouteOpening` does not put the pending route into the list:** in the route flow that would
  mark the destination "already flown" and drop its quote while the opening is shown. The page
  re-reads the list once the route is ACTIVE, as before.
- **Test change:** two `expect(open).toHaveBeenCalledWith(...)` right after a click became
  `await waitFor(...)` (see 11).

## 15. Hubs

- **Chosen:** `useHubs` keeps its shape. List: `useQuery(networkKeys.hubs.list())`. Pending hubs:
  `usePollUntilSettled` on `networkKeys.hubs.detail(id)` with `readHub(id)` =
  `listHubs().find(id)` (null = not visible yet), each read written into the list. Buy:
  `useMutation`; the guessed hub is written into the list at once (as before).
- **Invalidation after a buy:** `homeKeys.all` always (the dashboard's `hubs`). If the hub is ACTIVE
  at once (the free first hub) it is not polled, so the hubs list is invalidated with a normal
  refetch: the server's copy replaces the guess (the old one-shot re-read, still pinned by the
  HubsPage test "list called twice"). If it is pending, the list is marked stale only (polling
  brings the truth). Quotes are reset by the page (`invalidate()`), as before.
- **New test** `useHubs.test.ts` (there was none): stop condition, timeout + recheck, invalidation
  after both kinds of buy. Test change: two `expect(buy).toHaveBeenCalledWith("LHR")` became
  `await waitFor(...)`.

## 16. Audits

- **Chosen:** `useAudit` keeps its shape. History: `useQuery(networkKeys.audits.list(from, to))`,
  disabled without a pair; a failed read counts as "no audits" (as before: the panel still offers
  one). Request: `useMutation`; the pending audit is written to the front of the pair's list, the
  list marked stale, `homeKeys.all` invalidated (the fee leaves the wallet). The newest audit is
  polled (`networkKeys.audits.detail(id)`) while PENDING_PAYMENT; an audit accepted as already
  settled is read once for its result (the old "round -1" read). Each read is written into the
  pair's list, so `current`, `latestResult` and `lastCost` are derived from one list.
  A pair change resets the mutation (error, spinner) and, the list key being different, stops
  polling.
- **Shared hook change:** seeds get `initialDataUpdatedAt: 0`, so a settled seed never counts as a
  read made since polling started; it is read once. Test: "reads a settled seed once".
- **`pollRoute.ts` / `pollUntil.ts` deleted** with their tests: nothing imports them any more; the
  same cases (first read after one interval, null and failed reads, timeout, abort = unmount) are in
  `usePollUntilSettled.test.ts`.
- **New test** `useAudit.test.ts`. Test change: one `expect(request).toHaveBeenCalledWith(...)` in
  `NewRoutePage.test.tsx` became `await waitFor(...)`.

## 17. Quotes

- **Chosen:** `useQuotes` keeps its shape. One query per wanted airport (`useQueries`), keys
  `networkKeys.hubs.quote(iata)` / `networkKeys.routes.quote(from, iata)`, `staleTime` 60 s, so a
  quote is shared by every page that shows the airport (the old cache lived for one page).
- **At most 4 requests in flight:** React Query has no concurrency limit, so the `queryFn` runs
  through a small limiter (`createLimiter(QUOTE_CONCURRENCY)`, one per hook instance) that hands a
  finished request's slot to the next in line; a row the player has left is cancelled by React
  Query (the `queryFn` reads `signal`) and dropped from the line without a request.
- **`network.too_close` is data, not an error:** the `queryFn` returns `{ ok: false, error }` for
  it, so it is cached like a price; any other error is thrown, stays a query error, and is asked
  again on the next mount (both as before).
- **`invalidate()` is `resetQueries`** on both quote prefixes, not `invalidateQueries`: a price
  that moved (after a hub purchase or a route turning ACTIVE) shows "loading" again rather than
  the old number while it re-reads, as the old hook did.

## 18. Airport browser and search

- **Chosen:** `useAirportBrowser` keeps its shape: one `useQuery` per step (`worldKeys.continents()`,
  `.countries(c)`, `.airports(country)`), the deeper two `enabled` only on their step,
  `staleTime` Infinity (reference data). The old per-page `Map` caches are gone: the cache is now
  app-wide, so the hub page and the route flow share it. `retry()` refetches only the queries in
  error, as before (a loaded step is not reloaded).
- **`useAirportSearch`** (only the retired free-text form uses it, but it still reads server state):
  the text is debounced into state, then `useQuery(worldKeys.search(text))`, enabled only while
  the debounced text equals the current text; an answer to an older text is cached but never
  shown, and while typing the last shown results stay (as before).
- **New test** `useAirportBrowser.test.ts` (cache across steps, retry only what failed).

## 19. Fleet

- **Chosen:** `useFleet`, `useCatalogue`, `useActiveRoutes` keep their shapes; `FleetPage` and the
  widgets are unchanged apart from the `PollTuning` import. List: `useQuery(fleetKeys.aircraft.list())`.
  Aircraft waiting for a payment (`isWaitingForPayment`: PENDING_PAYMENT or a `pendingCheck`, the
  stop condition) are polled with `usePollUntilSettled` on `fleetKeys.aircraft.detail(id)`, each
  read written into the list. Commands are mutations: buy (optimistic row from the 202),
  reconfigure and assign (the server's aircraft), unassign (assignment cleared), check
  (`pendingCheck` set, which starts polling). The four aircraft commands share
  `mutationKey: fleetMutations.aircraftCommand`, and `busy` is derived with `useMutationState`.
  A 409 re-reads the aircraft and a `fleet.aircraft_not_found` drops it, as before (`onError`).
- **Invalidation after a write:** the aircraft list is marked stale (`refetchType: "none"`, the
  cache already holds the answer) and `homeKeys.all` is invalidated (fleet counts, wallet), also
  when a polled aircraft settles.
- **`useCatalogue`:** `useQuery(fleetKeys.models(routeId))`, `enabled` as before, `staleTime`
  5 min. **`useActiveRoutes`:** the network feature's `networkKeys.routes.list()` with
  `select` (ACTIVE only, sorted), so Fleet and Network share one cached route list. Both memoize
  `state`: `FleetPage` runs an effect on `catalogue.state`, and a new object per render would loop.
- **`pollAircraft.ts` deleted** with its test; `isWaitingForPayment` moved into `useFleet.ts` and
  its test into `useFleet.test.ts`.
- **A test sample was incomplete:** `fleetApi.test.ts` fed `listModels` a model with three fields;
  the schema rightly rejected it. The sample now uses the full `modelFixture`; the schema was not
  loosened.

## 20. Last clean-up: no read outside React Query

- **Chosen:** the deprecated `request<T>` is deleted (nothing used it). The two one-off re-reads
  after a rejected command (a route the server says is not active any more; an aircraft after a
  409) go through `queryClient.fetchQuery` on the entity's detail key instead of calling the api
  directly, so every server read in the app is a React Query fetch.
- **Checked:** `npm ci ; npm test ; npm run build` green (39 files, 319 tests). `npm audit --omit=dev`
  reports 0 vulnerabilities; the 6 findings of `npm audit` are in dev dependencies (vite, vitest,
  jsdom chain) and predate this branch.
