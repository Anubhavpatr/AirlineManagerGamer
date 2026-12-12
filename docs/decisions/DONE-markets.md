# DONE: Agent 1, feat/world-markets-home-hubs (round 4: world airport markets + Home hubs)

## Result

- `./gradlew :services:world-service:build :services:home-view-service:build`: **pass** (unit, web-slice,
  ArchUnit). world-service: 137 tests; home-view-service: 109 tests, of which 23 are new hub tests.
- **Not run locally** (Docker forbidden): `integrationTest`. Written for CI: the updated
  `WorldServiceIntegrationTest` (with a new whole-world browse test) and the new `HomeViewHubsIntegrationTest`.
  **The V3 / V5 SQL and the new JPQL queries have not yet run against PostgreSQL**; CI is their first run.
- Not pushed, not merged. Nothing outside world-service, home-view-service, ARCHITECTURE.md and docs was
  touched (no network-service, fleet-service, wallet-service, gateway, compose, CI, settings or frontend).

## Commits (oldest first)

1. `docs`: ADR 0014 + decisions log
2. `feat(world)`: V3 migration (countries, yearly passengers, 250 airports)
3. `feat(world)`: domain rules, browse API, additive `AirportResponse` fields
4. `test(world)`: rule boundaries, browse services, seeded-world integration test
5. `feat(home-view)`: `network.hub.events.v1` → `home_hub` (V5), `hubs` on `GET /api/home/me`
6. `test(home-view)`: hub domain, application, listener and integration tests
7. `docs`: ARCHITECTURE.md rows, amendment lines in ADR 0004 / 0005
8. `docs`: this report

## Files

**world-service**
- `db/migration/V3__countries_and_airport_markets.sql`: `country(code, name, continent)`;
  `airport.annual_passengers` (backfilled for the 122 V2 airports, then `NOT NULL`, `CHECK`); FK
  `airport.country_code → country`; 128 new airports. Totals: **250 airports, 148 countries, all six
  continents** (AF 35, AS 71, EU 55, NA 44, SA 24, OC 21). A `DO` block fails the migration if a country
  has no airport. V2 is untouched.
- domain: new `Continent`, `Country`, `AnnualPassengers`, `TrafficStars`, `TrafficStarsRule`,
  `TaxPerFlight`, `TaxPerFlightRule`, `AirportMarketRules`, `ContinentNotFoundException`,
  `CountryNotFoundException`. Changed: `Airport` (holds a `Country` and `AnnualPassengers`, adds
  `countryCode()`), `CountryCode.parse`.
- application: new `AirportView`, `ContinentSummary`, `CountrySummary`, `ListContinentsQuery`,
  `ListCountriesQuery`, `ListCountryAirportsQuery`, `CountryRepository` and their services.
  `GetAirportQuery` / `ListAirportsQuery` now return `AirportView`. `AirportRepository` gains
  `findByCountry` and `countByCountry`.
- adapters: `AirportResponse` (+5 fields), new `ContinentResponse`, `CountryResponse`, 3 endpoints in
  `WorldController`, 404 mapping in `ApiExceptionHandler`. `AirportJpaEntity` uses `@ManyToOne` to the new
  `@Immutable` `CountryJpaEntity`, and every airport query uses `JOIN FETCH`.
- config: `MarketProperties` (`app.world.market.*`, defaults in `application.yml` and in code).
- tests: `WorldTestData` (fixture), `AirportMarketRulesTest`, `ContinentAndCountryTest`,
  `MarketPropertiesTest`, `WorldBrowsingServicesTest`. Updated: `AirportTest`, `AirportServicesTest`,
  `InMemoryFakes`, `WorldControllerTest`, `WorldServiceIntegrationTest`.

**home-view-service**
- `db/migration/V5__create_home_hub.sql`
- domain: `HubId`, `HomeHub`, `HubProjection`
- application: `HubOpenedFact`, `ProjectHubUseCase`, `GetHomeHubsQuery`, `HomeHubRepository`,
  `ProjectHubService`, `GetHomeHubsService`
- adapters: `HubEventsListener` (listener id `home-view-hub-events`); `NetworkEvents` gains the hub
  constants; `HomeHubJpaEntity`, `HomeHubSpringDataRepository`, `HomeHubPersistenceAdapter` (advisory
  lock `home.hub:<hubId>`). `HomeResponse` gains `hubs`, and `HomeController` calls `GetHomeHubsQuery`.
- config: `UseCaseConfig` (2 beans), `KafkaTopicConfig` (+ DLT `network.hub.events.v1.home-view-service.dlt`)
- tests: `HubProjectionTest`, `ProjectHubServiceTest`, `InMemoryHomeHubRepository`,
  `HubEventsListenerTest`, `HomeViewHubsIntegrationTest`. Updated: `HomeControllerTest`.

**docs**: `docs/adr/0014-airport-markets-and-home-hubs.md` (new), amendment lines at the top of
`docs/adr/0004-home-view.md` and `docs/adr/0005-world-context.md`, `ARCHITECTURE.md` (section 3 World
row + "Traffic stars" and "Tax per flight" terms; section 6 `home_hub` columns, Home JSON and text; section 7
home-view consumer row for `network.hub.events.v1`), `docs/decisions/agent-markets.md`.

## Decisions (full list: `docs/decisions/agent-markets.md`)

- Continents follow **UN M49**: TR, GE, AM, AZ and the Middle East are in AS; RU and IS in EU; Central
  America and the Caribbean in NA; GU, PF and NC in OC. Territories with their own ISO code are countries.
- Stars and tax are **derived, not stored**; rules come from `app.world.market`. Tax uses integer
  division, rounded down.
- Codes in paths are accepted in lower case. A malformed country code (`GBR`) is
  `400 world.invalid_country_code` (like `400 world.invalid_iata`); a well-formed unknown code is
  `404 world.country_not_found`. Any unknown continent value is `404 world.continent_not_found`.
- Continents are always all six, in the order AF, AS, EU, NA, SA, OC. Countries are by name. A country's
  airports are by passengers descending, then IATA.
- Hub projection: same rules as routes (inbox, advisory lock, an older `occurredAt` is stale, same or
  newer replaces). No tombstones (no closing event yet). Hubs are ordered by `event_at`, then IATA, then id.
  `airline.hubIata` stays `null`.

## Contract questions (nothing in the frozen contract was renamed or retyped)

1. The contract does not say how a **malformed** country code should answer. I chose `400
   world.invalid_country_code` (consistent with the airport endpoint); "unknown codes: 404" still holds
   for well-formed codes. If the integrator reads the contract as "always 404", it is a one-line change
   in `WorldController` (catch the parse error and throw `CountryNotFoundException`).
2. **Continent order** and **hub order** are not specified in the contract. The orders I chose are
   documented in ADR 0014.
3. **`airline.hubIata`** in Home v1 could now be filled from the first hub. I left it `null` because the
   contract says nothing else changes. It is a candidate for a follow-up.
4. **Stars and tax exist in two places**: World computes them for display, and Network (ADR 0015)
   computes stars for the audit fee and result. The defaults match the brief (5/15/30/60 M; 500 +
   pax / 20,000). Check that Network uses the same thresholds, the same rounding (down) and the same
   passengers source (`annualPassengers` from `GET /api/world/airports/{iata}`).

## What Agent 4 must watch when merging

- **CI is the first run of the SQL and JPQL.** Watch `WorldServiceIntegrationTest` (Flyway V3 with its
  `DO $$` block; Hibernate `validate` of `country` and `airport.annual_passengers`; the `JOIN FETCH` and
  `GROUP BY` queries) and `HomeViewHubsIntegrationTest` (V5, the listener on `network.hub.events.v1`).
- **Data facts changed in existing tests:** `GET /api/world/airports` now returns 250 rows, and the first
  row is `ABJ` (it was `ACC`). `?q=london` → `LGW, LHR, STN`; `?q=São` → `CGH, GRU`. Any other
  agent's tests or the frontend's fixtures that assume 122 airports or those results need updating.
- **Network ACL compatibility:** network-service and fleet-service read `AirportResponse` with Spring
  Boot's `RestClient` mapper (unknown properties ignored), so the five new fields are safe. If Agent 2's
  `WorldAirportV1` reads `annualPassengers` / `trafficStars` / `taxPerFlight`, the names and types are:
  `annualPassengers` long, `trafficStars` int, `taxPerFlight` long, `countryName` string, `continent`
  string.
- **ARCHITECTURE.md merge:** Agent 2 adds network rows near mine: the ubiquitous-language table right
  after "Runway category", the topic list, the event catalogue and the section 7 consumer table (my new
  row sits just above the home-view fleet row). Expect textual conflicts there. Keep both sides.
- **The brief and inventory are still at the repo root** (`hubs-route-buying-brief.md`,
  `feature-inventory.md`). Their headers say "copy to `docs/next/`". I did not move them (out of my
  scope). Do it once on merge, so the links in ADR 0014 and the decision logs resolve.
- The home-view listener id `home-view-hub-events` follows the existing pattern, so with Spring Kafka's
  `idIsGroup = true` it is also its actual consumer group. This existing behaviour is already noted in
  `agent-fleetworld.md` #10; the DLT name uses `home-view-service`, as specified.
- Frontend (Agent 3): `hubs` is always an array (never `null`). Each item has exactly `hubId`, `iata`,
  `latitude` and `longitude`.
