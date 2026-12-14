# DONE: frontend agent, round 11 (Services page, multiple-aircraft orders, crisis card)

Branch `feature/services-ui`, not pushed. Brief: `docs/next/round-11-brief.md` Part 3. ADR:
`docs/adr/0040-frontend-services-orders-crisis.md`. Decision log: `docs/decisions/agent-servicesui.md`
(decisions 1 to 18). `feature/services` and `feature/fleet-orders` are merged in (`--no-ff`, no
conflicts) after their READY files appeared.

## What changed

- **`/services`** (`features/services`, dock link "Services", `paths.services`, route in `App.tsx`):
  today's totals (points per characteristic, cost per passenger); three groups (Ground, Cabin, Partners)
  of four services; each service a radio group −2..+2 in a fieldset with Apply; each setting described
  by its effect preview from the catalogue (`settingEffect`, a plain tested function); ±2 locked without
  research, with "Unlock in Research"; today's setting and the pending one with its date; the control
  disabled during the cooldown with `changeableAt` in game time; the four `operations.*` codes in words
  (the cooldown's `changeableAt` locks at once). A change caches the answer and invalidates services,
  characteristics and Home. `servicesKeys` / `servicesMutations` in one object each.
- **Characteristics panel**: "+14 from services" per characteristic when the additive `services` block
  is present and non-zero; a link to Services.
- **Fleet purchase**: "Number of aircraft" 1..10 on the buy form. Quantity 1 keeps
  `POST /api/fleet/aircraft` (no quote read). From 2 the debounced quote shows the discount as a
  percentage with one decimal, the price per aircraft, the total and the cap; the order posts to
  `POST /api/fleet/orders` and its status line follows it with `usePollUntilSettled` until COMPLETED,
  REJECTED or TIMED_OUT (PAID keeps polling), with "n of N aircraft created", "Still processing" and
  Check again; the fleet list and Home are invalidated as aircraft are created. `orderKeys` in one
  object under the fleet root. New codes `fleet.invalid_quantity`, `fleet.order_not_found` in words.
- **Home crisis card**: `shouldShowCrisisCard(home)` (`standing.sevenDayAverage < 0`, null-tolerant);
  our words, the average daily loss and five tips linking to Operations, Bank, Staff, Research and
  Services; dismissible for the session (`sessionStorage` in try/catch).
- **Web pacts** (all call the real api functions, frozen provider-state strings):
  `features/services/api/servicesApi.pact.test.ts` (new, 10 interactions); 13 order interactions in
  `fleetApi.pact.test.ts`; the `services` block in the characteristics interactions of
  `operationsApi.pact.test.ts`; a negative `sevenDayAverage` in `homeApi.pact.test.ts`.
  `contracts/pacts/web-operations-service.json`, `web-fleet-service.json`, `web-home-view-service.json`
  regenerated and committed; two consecutive `npm run test:pact` runs write the same bytes and leave
  `contracts/pacts` unchanged.
- **Docs**: ADR 0040, ARCHITECTURE.md section 6 frontend tree, the decision log.

## Verified locally

- `npm ci ; npm test` (90 files, 860 tests) `; npm run build ; npm run test:pact` (13 files, 196 tests): green.
- Beyond what was asked (no backend code changed): the provider verifications
  `:services:operations-service:test`, `:services:fleet-service:test`,
  `:services:home-view-service:test` with `--tests "*WebHttpPactProviderTest*"` on the merged branch:
  operations 31/31, fleet 45/45, home-view 12/12, every new interaction included. This caught one
  mistake (decision 16), which is fixed.

## Depends on backend fields (all present on the merged branches)

- `GET/PUT /api/operations/services`, `/services/catalogue` and the four error codes (READY-services-api.md).
- `services` on `GET /api/operations/characteristics` (top-level object, six keys; read `.optional()`).
- `GET /api/fleet/orders/quote`, `POST /api/fleet/orders`, `GET /api/fleet/orders/{id}` (READY-orders-api.md).
- `standing.sevenDayAverage` on Home (existing field).

## Not done, or done differently, and why

- **PAID, REJECTED, TIMED_OUT order statuses** have no provider state of their own (F-d freezes two):
  pinned through the status regex on "has an order being paid" (decision 15).
- **`fleet.model_not_found` on the order endpoints** has no interaction: no frozen state answers it there
  (decision 15). Its words exist; it stays pinned on `POST /api/fleet/aircraft`.
- **Services `gameDay` null** has no frozen provider state: covered by the schema test only (decision 14).
- **Negative `sevenDayAverage`** uses the existing "has a full dashboard" state with an integer matcher:
  home-view gets no new state this round (decision 16).
- **Flaky tests seen on this loaded machine** (other agents were building at the same time): the
  pre-existing real-timer tests "says 'still processing' …" in `NetworkPage.test.tsx` and
  `FleetPage.test.tsx` each failed once in a full run and passed when re-run alone; one `test:pact` run
  failed two random interactions with "The server could not be reached" (the mock server), and the next
  two runs passed. The FleetPage one was made worse by a first version of the order poll; that was
  fixed (decision 18).

## Not verified locally

- The full `./gradlew build` and `./gradlew pactConsumerTests` (only the three provider tests above ran).
- The e2e smoke and the full Docker stack (no Docker, as instructed).
- The page in a real browser against the running services.
