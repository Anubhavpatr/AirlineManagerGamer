# ADR 0034: Frontend pacts (consumer `web`), first replacements, no Pact Broker yet

- Status: accepted
- Date: 2026-12-14
- Builds on: [ADR 0033](0033-pact-contract-testing.md) (Pact between services), ARCHITECTURE.md section 10.
- Contract: `docs/next/round-10-brief.md` Part 1 (P10-a to P10-d).
- Decision log: `docs/decisions/agent-pactweb.md`.

## Context

Round 9 put every service-to-service contract under Pact, but the browser was still guarded only by its
zod schemas and by fetch-mocked api tests with copied JSON. These say what the client expects. Nothing
checked that the services actually send it. Every frontend round had at least one schema that guessed a
field the backend sends differently.

## Decision

### 1. The frontend is Pact consumer `web` (P10-a)

- **Library:** `@pact-foundation/pact` **17.1.4** (exact, devDependency; `engines.node >=22`), `PactV4` with
  `SpecificationVersion.SPECIFICATION_VERSION_V4`, `MatchersV3`. Node **24** in CI, the frontend image and
  the e2e job.
- **One consumer test per api module** (`src/features/<f>/api/<module>.pact.test.ts`, first line
  `// @vitest-environment node`). It calls the **real api function**, so the request is the one the app
  sends and the answer goes through the **real zod schema**, and it asserts the parsed value. Helpers live
  in `src/shared/testing/pact/webPact.ts` (`webPact(provider)`, `playerState(...)`, `authHeaders()`,
  `PROBLEM_HEADERS`, `problem(code)`, `useMockServer(server)`).
- **Seam:** `shared/api/httpClient.ts` reads its base URL through a function; `shared/api/testing.ts`
  exports `setApiBaseUrlForTests(url)`. This is the only main-code change for the pacts. The pact path is the
  gateway path the service receives (`/api/...`).
- **Auth:** `Authorization` matched by `regex("Bearer [A-Za-z0-9._-]+", "Bearer pact.token")`; state
  `"player 11111111-2222-4333-8444-555555555555 is logged in"` (plus `" and <what>"` for data).
- **Interactions:** per endpoint, the success shape the screen reads (every field the schema requires),
  one interaction per error code the api module maps, one per nullable block the screen reads
  (`"<METHOD> <path>: <field> null"`). Instants and dates use `regex` with a fixed example (17.1.4 does have
  `datetime`; `regex` keeps every rule one the JVM verifier certainly supports). Arrays use `eachLike(…, 1)`
  or an explicit empty array.
- **Files:** `contracts/pacts/web-<service>.json`. `npm run test:pact` first deletes `web-*.json`
  (`frontend/web/scripts/clean-web-pacts.mjs`; pact-js documents neither merge nor overwrite) and then
  runs `vitest.pact.config.ts`, one file at a time. Two runs give byte-identical files. `npm test` excludes
  `*.pact.test.ts`.
- **Round 10 pacts (172 interactions):** auth 2, banking 25 (incl. loan extension), fleet 32, home-view 11,
  network 25, operations 21, player 8, progression 14, research 14, staff 11, wallet 1, world 8. The staff
  endpoints and the loan extension use small local request helpers with the brief's paths and shapes,
  because their api modules come with `feature/staff-ui`. When those land, the tests should call the
  modules' functions and keep the interactions.

### 2. Provider verification in each service's web slice (P10-b)

`src/test/java/.../contract/pact/WebHttpPactProviderTest.java` in every service the frontend calls, tag
`pact-provider`, `@PactFilter("Synchronous/HTTP")`, `@WebMvcTest` with all controllers of the service,
`@Import(SecurityConfig.class)`, `PactVerificationInvocationContextProvider` + `MockMvcTestTarget`,
`@MockBean` ports, a mocked `JwtDecoder` whose `Jwt` subject is the state's player, `@State` methods that
stub the ports **for that player** (so the test also proves the player comes from the JWT). world-service
keeps its `WorldHttpPactProviderTest` and gains the `web` states. Every `<Self>MessagePactProviderTest`
now filters `Asynchronous/Messages`, because `web-<service>.json` names the same provider.

**Found by the pacts:** operations-service left `faresChangeableAt` out of a route market when the fares
may change now (class-level `NON_NULL`), and the web schema needs the key (`string | null`). Fixed in
`MarketResponse` (`@JsonInclude(ALWAYS)` on that field), commit `fix(operations)`.

### 3. First replacements of hand-written contract tests (P10-c)

Rule (round 9 P-f): a hand-written contract test is removed only when **every variant it covers is a pact
interaction**, in its own commit naming them. We read "test" as **one test case** (`it`/`@Test`): a case
whose variant is an interaction goes, and a file goes when all its cases go. Cases that pin client
behaviour (URL encoding, contract-breaking bodies, unknown types, DLT routing, caching) are not contract
variants and stay. Domain, application and web-slice tests are not contract tests and stay.
`OutboxDomainEventPublisherTest` (every service) stays: it pins fields no consumer reads.

**Frontend (fetch-mocked api tests and schema samples):**

| Test (cases) | Variants | Covering interactions | Verdict |
|---|---|---|---|
| `worldApi.test.ts`: airport, unknown airport, continents, countries, country airports, unknown continent/country (6) | success shapes, three 404 codes | `GET /api/world/airports/{iata}`, `…: world.airport_not_found` (added), `GET /api/world/continents`, `GET /api/world/continents/{code}/countries`, `GET /api/world/countries/{code}/airports`, `…: world.continent_not_found`, `…: world.country_not_found` | **removed** (6 cases) |
| `worldApi.test.ts`: search with encoded `q` | reserved characters in the query | none | keep |
| `networkApi.test.ts`: open, read, close, open errors (3), close/read errors (5 cases) | 202, 200, 204, five codes | `POST /api/network/routes` (+ `same_airport`, `airport_not_found`, `route_exists`), `GET /api/network/routes/{routeId}` (+ `route_not_found`), `DELETE …` (+ `route_not_active`) | **removed** |
| `networkApi.test.ts`: list with `distanceKm` null | a null the provider never sends (`long`) | none possible | keep |
| `networkApi.hubs.test.ts`: hubs, hub quote, buy hub, `hub_exists`, route quote, quote rejections (2), round 4 route fields, request audit, audit codes (9 cases) | success shapes, `activeAt` null, five codes | `GET /api/network/hubs` (+ `: activeAt null`), `GET …/hubs/quote`, `POST …/hubs` (+ `hub_exists`), `GET …/routes/quote` (+ `hub_required`, `too_close`), `GET`/`POST /api/network/routes`, `POST …/audits` (+ `hub_required`), `GET …/audits/{auditId}: network.audit_not_found` | **removed** |
| `networkApi.hubs.test.ts`: audit list with a pending audit | a pending entry inside the list | the list interaction has a completed audit only | keep |
| `fleetApi.test.ts`: buy, cabin/assign/unassign/check, ProblemDetail (3 cases) | 202, 200, 204, `out_of_range` | `POST /api/fleet/aircraft`, `PUT …/cabin`, `PUT …/assignment` (+ `fleet.out_of_range`), `DELETE …/assignment`, `POST …/checks` | **removed** |
| `fleetApi.test.ts`: models with encoded `routeId`; list with an unassigned aircraft | encoding; null inside the list | none (the list interaction is assigned) | keep |
| `fleetApi.round6.test.ts`: sell, `sale_value_changed`, schedule (3 cases) | 202, 409, 200 | `POST …/sale` (+ `fleet.sale_value_changed`), `PUT …/schedule` | **removed** |
| `fleetApi.round6.test.ts`: sale quote with encoded id | encoding | none | keep |
| `profileApi.test.ts`: read, replace with null avatar, rejected value, not found (4 cases) | 200, `avatarUrl` null, 400, 404 | `GET /api/players/me` (+ `: avatarUrl null`, `: player.not_found`), `PUT /api/players/me/profile: avatarUrl null`, `…: player.invalid_avatar_url` | **removed** |
| `profileApi.test.ts`: contract-breaking body; `PlayerProfileSchema` cases | invalid input | none possible | keep |
| `authApi.test.ts`: accepts auth-service's answer | the copied answer | `POST /api/auth/register`, `POST /api/auth/login` | **removed** |
| `authApi.test.ts`: answer without token | invalid input | none possible | keep |
| `*/api/schemas*.test.ts`, `homeApi.schema.test.ts`, `homeApi.round9.test.ts` (banking, fleet, network, operations, progression, research, home) | table-driven valid **and** invalid samples, absent additive fields, wording | partly; the valid rows carry tolerance variants (absent or null optional fields) no provider sends | keep (brief: schema tests stay for invalid input) |
| `shared/api/httpClient.test.ts` | client behaviour (401 logout, non-JSON, unreachable) | none | keep (not a contract test) |

**Backend (listener tests with copied producer JSON, world client adapters):** each class below also
covers variants a pact cannot express: ignored event types, other versions, unprocessable payloads sent
to the DLT, caching, the no-transaction guard. A pact describes only valid messages. Verdict for all:
**keep**.

| Test | Pact-covered variants | Not coverable |
|---|---|---|
| banking `ListenersTest` | `ResearchCompleted` effects, wallet answers, `GameWorldStarted` | unknown kinds/fields, missing effects, `ResearchStarted` ignored, no player → unprocessable |
| fleet `ListenersTest`, `ResearchEventsListenerTest` | wallet answers, route events, unlock JSON | bad wallet records, unknown kinds, null entries, other events ignored, DLT |
| home-view `FleetEventsListenerTest`, `HubEventsListenerTest`, `OperationsEventsListenerTest`, `ProgressionEventsListenerTest`, `RouteEventsListenerTest`, `WalletEventsListenerTest` | each event's success shape | clamped outcomes, whole-number coordinates, other types ignored, unknown versions, bad payloads, missing currency |
| network `WalletEventsListenerTest` | `WalletDebited`, `WalletDebitRejected` | other events whatever their shape, unprocessable answers |
| operations `ListenersTest`, `LoanAndProgressionListenersTest`, `ResearchEventsListenerTest`, `StaffEventsListenerTest` | current shapes | pre-round-7 shapes, missing fields, fallbacks to the envelope time, DLT |
| progression, research, staff `ListenersTest` | current shapes | bad days, missing ids, malformed clock, other events and versions |
| wallet `WalletCommandsListenerTest` | `DebitRequested`, `CreditRequested` | unknown commands/versions, missing fields, invalid values, malformed JSON |
| network and operations `WorldAirportCatalogueTest`, fleet `WorldRunwayCategoriesTest` | the world airport answer | caching, 404 not cached, server errors, unreachable world, transaction guard |

**Round 9 clean-up:** `previousStars`/`previousPosition` and their null interactions are gone from
`ProgressionEventsPactTest` (Home does not read them), together with their two `@PactVerifyProvider`
methods. `home-view-service-progression-service.json` was regenerated.

### 4. Pact Broker: no, not in round 10 (P10-d)

1. Consumers and providers live in one repository and are built, verified and released from the same
   commit. The broker's main product, the `can-i-deploy` matrix across independently versioned
   pacticipants, would always answer about one version.
2. Git already versions the pact files, and the `contracts` job already fails on drift (now including
   `npm run test:pact`).
3. A broker is one more stateful service (`pactfoundation/pact-broker` with PostgreSQL) plus credentials
   in CI, against our "no new secrets" rule.
4. Pending and WIP pacts solve a cross-team timing problem we do not have: a consumer and its provider
   change in the same branch.

**Revisit** when any service gets its own release pipeline or environment. Then publish pacts and
verification results from CI, record deployments, and gate each deploy with `can-i-deploy`.

## Consequences

- A frontend schema that guesses a field, or a controller that drops one, now fails the build: the web
  provider verifications run in `./gradlew build`, and the `contracts` job fails when a consumer
  change was committed without its regenerated pact.
- A new or changed endpoint the browser calls ships with its `web` interaction and its provider `@State`
  in the same branch (ARCHITECTURE.md section 13).
- Gradle's `test` task does not declare `contracts/pacts` as an input. Locally, after regenerating a
  pact, run the provider with `--rerun` (CI always starts clean).
- The gateway still has no pact (it forwards bytes; round 9 P-d).
