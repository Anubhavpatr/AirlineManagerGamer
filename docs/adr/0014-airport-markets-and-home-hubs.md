# ADR 0014: Airport market data in World, and hubs on the Home screen

- Status: accepted
- Date: 2026-12-12
- Changes: ADR 0005 (airports gain country name, continent, yearly passengers, traffic stars and tax
  per flight; three browse endpoints; the world grows to about 250 airports), ADR 0004 and
  ARCHITECTURE.md section 6 (Home response v1 gains `hubs`, additive)
- Related: ADR 0015 (network-service owns the `Hub` aggregate and publishes `network.hub.events.v1`),
  ADR 0016 (frontend airport browser and first-hub flow), round 4 brief
  (`hubs-route-buying-brief.md`, "Frozen contract")

## Purpose

Round 4 makes expansion a decision: routes start at a hub the player owns, the destination is picked
from a browsable world, and a destination's worth is visible. Two parts sit outside Network:

1. **World** must describe each airport as a market (yearly passengers, traffic stars, tax per
   flight) and let the player browse continent, then country, then airports.
2. **Home** must show the player's hubs, so the frontend knows when to ask for the first (free) hub.

Both contracts were frozen before the agents started; this ADR records how they are implemented.

## Part 1: World

### Data (migration `V3__countries_and_airport_markets.sql`)

- New table `country(code PK, name UNIQUE, continent)`. `code` is the ISO 3166-1 alpha-2 code
  already used as `airport.country_code`; `continent` is one of `AF`, `AS`, `EU`, `NA`, `SA`, `OC`.
  `airport.country_code` gains a foreign key to it.
- New column `airport.annual_passengers BIGINT NOT NULL` (0 to 1,000,000,000). The 122 airports of
  `V2` are backfilled in the same migration; `V2` is not edited.
- About 130 airports are added: **250 airports, 148 countries and territories, all six continents,
  every country with at least one airport** (the migration fails if a country has none). Real IATA
  codes, names, cities and approximate coordinates; yearly passengers and runway lengths are our own
  rounded estimates, not copied from any game's table.
- **Continent rule:** the UN M49 geoscheme, so the assignment is not a judgement call per country.
  Consequences a player may notice: Turkey, the Caucasus and the Middle East are in Asia, Russia and
  Iceland in Europe, Egypt in Africa, Central America and the Caribbean in North America, Guam and
  French Polynesia in Oceania. Territories with their own ISO code (Hong Kong, Macau, Taiwan, Puerto
  Rico, Guam, New Caledonia, French Polynesia) are listed as countries.
- Country name is stored once, in `country`; airports reference it by code.

### Domain (pure Java, `world.domain.model`)

| Type | Rule |
|---|---|
| `Continent` (enum) | `AF` Africa, `AS` Asia, `EU` Europe, `NA` North America, `SA` South America, `OC` Oceania. `Continent.parse` is lenient (trim, upper case); anything else is `404 world.continent_not_found`. |
| `Country` (record) | `CountryCode code`, `name` (1..100 chars), `Continent continent`. |
| `AnnualPassengers` (record) | whole passengers per year, `0..1,000,000,000`. |
| `TrafficStars` (record, 1..5) + `TrafficStarsRule` | stars are the number of thresholds met plus one. Defaults: 2 stars from 5,000,000, 3 from 15,000,000, 4 from 30,000,000, 5 from 60,000,000 (so "below 5 M = 1, below 15 M = 2, below 30 M = 3, below 60 M = 4, otherwise 5"). Thresholds must be positive and strictly increasing. |
| `TaxPerFlight` (record, whole CASH) + `TaxPerFlightRule` | `base + annualPassengers / passengersPerUnit`, integer division (rounded down). Defaults: base 500, 20,000 passengers per extra unit. |
| `AirportMarketRules` | the two rules together; `DEFAULT` holds the defaults above. |

Stars and tax are **derived, never stored**, like `runwayCategory` (ADR 0012): retuning them is a
configuration change, not a data migration. Configuration (`application.yml`):

```yaml
app.world.market:
  traffic-stars-from: [5000000, 15000000, 30000000, 60000000]   # 2, 3, 4 and 5 stars
  tax-per-flight-base: 500
  tax-per-flight-passengers-per-unit: 20000
```

Network (ADR 0015) computes stars for its audit from the passengers it reads through its World ACL;
both sides must use the same defaults. If one is retuned, retune the other in the same change.

### API (JWT required; additive)

`AirportResponse` (every endpoint that returns an airport) gains `countryName` (string),
`continent` (`AF`..`OC`), `annualPassengers` (whole number), `trafficStars` (1..5) and
`taxPerFlight` (whole CASH). Existing fields are unchanged.

| Call | Result |
|---|---|
| `GET /api/world/continents` | `[ { code, name, countries, airports } ]`, all six, in the order AF, AS, EU, NA, SA, OC |
| `GET /api/world/continents/{code}/countries` | `[ { code, name, continent, airports } ]` sorted by name; `404 world.continent_not_found` |
| `GET /api/world/countries/{code}/airports` | `[ Airport ]` sorted by `annualPassengers` descending, then IATA; `404 world.country_not_found` |

Codes are accepted in lower case. A country code that is not two letters is `400
world.invalid_country_code` (the existing value-object rule, like `400 world.invalid_iata` for
airports); a well-formed code with no country is `404`. A continent code has no "malformed" case: any
value that is not one of the six is `404`.

## Part 2: Home, `home_hub`

### Consumed contract

Topic `network.hub.events.v1`, key `playerId`, `eventVersion` 1, consumer group
`home-view-service`, DLT `network.hub.events.v1.home-view-service.dlt` (declared by home-view like
its other DLTs; the topic itself is declared by network-service):

| Event | Payload read (others ignored) | Effect |
|---|---|---|
| `network.HubOpened` | `hubId`, `playerId`, `iata`, `latitude`, `longitude` | upsert `home_hub` |
| `network.HubPurchaseCancelled` | – | ignored (a cancelled purchase never became a hub) |
| any other type | – | ignored |

Our own payload record (`HubEventsListener.HubOpenedV1`) ignores unknown fields (`runwayCategory`,
`free`, `price`). Malformed JSON, an `eventVersion` other than 1, a missing coordinate or an invalid
id, IATA code or coordinate is not retryable and goes to the DLT.

### Decisions

1. **Table.** `home_hub(hub_id PK, player_id, iata, latitude, longitude, event_at)`, migration
   `V5__create_home_hub.sql`, index on `(player_id, event_at)`, `CHECK`s on the IATA format and the
   coordinate ranges. No foreign key to `home_dashboard` (hub events may arrive first).
2. **Same rules as the routes projection (ADR 0009).** Inbox by `eventId` first (a duplicate takes
   no lock and changes nothing), then a transaction-scoped advisory lock on `home.hub:<hubId>`
   (ADR 0001), then upsert. A `HubOpened` that occurred before the stored one is stale and ignored;
   an equal or later one replaces the row. No tombstones: there is no hub-closing event in this
   round (selling or moving hubs is out of scope). When one appears, it gets a tombstone like
   `home_route_closed`.
3. **Read path.** A separate `GetHomeHubsQuery`, called by `HomeController` after
   `GetHomeDashboardQuery`, like routes and fleet. So `404 home.not_ready` still wins when only hubs
   exist, and `HomeDashboard` is unchanged.
4. **Order.** Hubs are listed in the order they were opened (`event_at`), then by IATA code and id,
   so the first hub is first.
5. **`airline.hubIata` stays `null`.** The frozen contract adds `hubs` and says nothing else
   changes. Filling `airline` is the Player context's job (airline name and logo, ADR 0002).

### Home response v1, amended (additive)

```json
"hubs": [ { "hubId": "…", "iata": "DXB", "latitude": 25.2528, "longitude": 55.3644 } ]
```

`hubs` is always an array: `[]` until the player's first `network.HubOpened` has been projected. The
frontend reads an empty list as "choose your first hub". Every other field of v1 is unchanged.
Clients ignore unknown fields, so this is not a new version.

## Consequences

- World's airport responses grow by five fields; existing clients are unaffected.
- Network and the frontend can browse 250 airports without a search box; the list of a country is
  short enough that paging is not needed.
- `home_hub` is not a source of truth: the authoritative hub list (with status, price and route
  totals) is `GET /api/network/hubs`.
- Stars and tax are computed in two places (World for display, Network for the audit). Their defaults
  are the same today; the integrator should compare them field by field when merging.
- If `network.HubOpened` changes shape it needs a new `eventVersion` (section 7); this consumer sends
  unknown versions to its DLT.

## Amendment (round 7, [ADR 0023](0023-operations-upstream-and-home.md))

- World derives a fourth market figure: `marketSize` 1..10 by `MarketSizeRule` (nine thresholds in
  `app.world.market.market-size-from`; defaults 1 M, 2.5 M, 5 M, 8 M, 14 M, 20 M, 29 M, 41 M, 57 M
  yearly passengers). `AirportResponse` gains `marketSize` (additive). Never stored, no migration.
  Operations sizes route demand with it.
