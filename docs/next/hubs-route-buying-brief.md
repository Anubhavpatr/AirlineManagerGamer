# Brief: hubs, the destination picker, paid audits and subsidised route prices (round 4)

> Status: **implemented, see ADR 0014 to 0016** ([0014](../adr/0014-airport-markets-and-home-hubs.md),
> [0015](../adr/0015-network-hubs-audits-and-pricing.md), [0016](../adr/0016-frontend-hubs-and-airport-browser.md)).
> Merged on `main` in round 4; fast checks passed, the end-to-end check is pending in CI (`e2e` job).
> The **Frozen contract** section is authoritative: all three builders work against it in
> parallel, and nobody changes it alone. Read `ARCHITECTURE.md` (sections 3, 5, 6, 7, 12, 13),
> ADR 0001, 0002, 0005, 0008, 0011, 0012 and `docs/next/feature-inventory.md` first.
> ADR numbers this round: **0014** (world data + Home hubs), **0015** (network hubs, audits and
> pricing), **0016** (frontend). The operations brief moves from ADR 0014 to **0017**.

## Why

Today a player can open a route between any two airports, at one flat price, with no information
about the destination. The reference game works differently, and the difference is what makes
expansion a decision: routes start at a **hub** you own, the destination is chosen from a browsable
world, an **audit** reveals what a destination is worth, and route prices start cheap but rise as
you open more routes from the same hub (which makes buying another hub attractive).

## Where the mechanics come from

Notes in our own words from the Help Center pages "How to open a route", "How to develop my
airline with new Hubs?", "How does the airline network work?", "The Finder map", "The Expansion
map", "General R&D", "What is the internal audit used for?" and "How does my accounting work?".
Our numbers, names, wording and look are our own.

| Rule | Source says | Marked |
|---|---|---|
| Routes start at an owned hub | yes | source |
| First hub is free, chosen at the start | yes | source |
| Hub price depends on the airport's passenger traffic | yes | source |
| Hub shows yearly passengers, accepted aircraft categories (from runway), total route km, taxes | yes | source |
| Destination is picked by country (map or drop-down), with filters for category, price, distance | yes | source |
| Minimum route distance 100 km | yes | source |
| An external audit shows traffic as stars, airport tax per flight and demand per passenger class | yes | source |
| Audits cost money (research that cuts audit costs exists) | yes | source |
| Route prices carry subsidies that shrink with every route opened; buy a new hub when they are gone | yes | source |
| **Continent, then country, then airport list** | not in the pages read | **our design** |
| Audit fee amount, hub price formula, discount curve, demand formula, star thresholds, tax formula | not given | **our design** |
| A new hub restarts the cheap prices | implied by "buy a new hub" | our reading, recorded in ADR 0015 |

## Bounded contexts and ownership

| Concept | Owner | Why |
|---|---|---|
| Airport market data (continent, country name, yearly passengers, traffic stars, tax per flight) | **World** (reference data, derived or seeded) | Airports are World's. |
| **Hub** (an airport a player owns), hub purchase saga | **Network** | Same machinery as `Route`: world ACL, wallet saga, timeout, refund. |
| **RouteAudit** (paid look at a destination) | **Network** | Same saga; the result is a snapshot. |
| Route price (gross, discount, net) | **Network** | Network already prices routes (ADR 0008). |
| Demand estimate shown in the audit | **Network**, `DemandEstimator` pure domain function | Phase 7 (operations) will take it over; ADR 0015 notes the move. |
| Hubs shown on Home | **home-view** projection | Home reads, never calls. |
| Airline name and logo | Player (ADR 0002), still deferred | Not needed here. |

New ubiquitous language (add to section 3): **Hub**, **Hub price**, **Accepted category**,
**Route quote**, **Gross price**, **Discount**, **Audit**, **Traffic stars**, **Tax per flight**.

## Our design choices (defaults live in config; ADRs record the final numbers)

- **First hub is free** and becomes ACTIVE immediately (no wallet debit). Every later hub is paid
  through the wallet saga. Default hub price: `(100,000 + 0.01 x annualPassengers) x (1 + 0.5 x
  hubsAlreadyOwned)`, whole CASH units. A player has at most one hub per airport.
- **Route price** keeps today's formula as the **gross price** (`50,000 + 100 x km`), and subtracts
  a **discount**: `discountPercent = max(0, round(70 x 0.85^n))` where `n` is the number of routes
  ever opened at that hub (closing a route never restores the discount). A new hub starts again at
  70 %. The price shown before buying is the price charged, except for a race between two
  simultaneous requests, where the charge is computed again under the hub lock.
- **Audit** costs `10,000 x trafficStars(destination)` CASH, paid through the wallet saga. Result
  is a snapshot (route category, traffic stars, tax per flight, weekly demand per class each way,
  the route quote at that time). Repeating an audit costs again.
- **Traffic stars** 1 to 5 from yearly passengers: below 5 M = 1, below 15 M = 2, below 30 M = 3,
  below 60 M = 4, otherwise 5. **Tax per flight** `500 + annualPassengers / 20,000`.
- **Route category** = lower of the two airports' runway categories (fits ADR 0011's rule).
- **Weekly demand** (audit only, our formula, ADR 0015): proportional to
  `sqrt(paxA x paxB) / (distanceKm / 1000 + 1)`, split 80 / 15 / 5 % over economy, business, first.
  Pure function, tested, documented as a placeholder for phase 7.
- All numbers above are **defaults in configuration**, not constants in the code.

## Frozen contract

### World (additive; existing calls keep working)

`AirportResponse` gains: `countryName` (string), `continent` (`AF`, `AS`, `EU`, `NA`, `SA`, `OC`),
`annualPassengers` (whole number, passengers per year), `trafficStars` (int 1..5), `taxPerFlight`
(whole CASH units). Existing fields unchanged.

| Call | Result |
|---|---|
| `GET /api/world/continents` | `[ { code, name, countries, airports } ]` |
| `GET /api/world/continents/{code}/countries` | `[ { code, name, continent, airports } ]` sorted by name |
| `GET /api/world/countries/{code}/airports` | `[ Airport ]` sorted by `annualPassengers` descending |

`code` of a country is the ISO 3166 two-letter code already used as `countryCode`. Unknown codes:
`404` with `world.continent_not_found` / `world.country_not_found`. Data: about 250 airports on all
six continents, at least 60 countries, every country with at least one airport, numbers
approximate and our own.

### Network: hubs

| Call | Result |
|---|---|
| `GET /api/network/hubs` | `200` `[ Hub ]` |
| `GET /api/network/hubs/quote?iata=` | `200` `{ iata, price, free, hubsOwned }` |
| `POST /api/network/hubs` `{ "iata": "DXB" }` | `202` `{ hubId, status, price }` (`status` is `ACTIVE` at once when the hub is free) |

`Hub` = `{ hubId, iata, name, city, countryCode, status, price, free, runwayCategory,
annualPassengers, taxPerFlight, routeCount, totalRouteKm, cancelReason, requestedAt, activeAt }`
with `status` `PENDING_PAYMENT | ACTIVE | CANCELLED`; `routeCount` and `totalRouteKm` count the
hub's ACTIVE routes; `cancelReason` and `activeAt` can be null. Accepted aircraft categories are
`1..runwayCategory`.

### Network: routes (body unchanged, rules tightened)

`POST /api/network/routes { from, to }` now requires `from` to be an ACTIVE hub of the player.

| Call | Result |
|---|---|
| `GET /api/network/routes/quote?from=&to=` | `200` `{ from, to, distanceKm, grossPrice, discountPercent, price, routesOpenedAtHub, nextDiscountPercent }` |
| `POST /api/network/routes` | `202` `{ routeId, status, cost, grossCost, discountPercent }` |

`Route` responses gain `hubId` (null for routes created before this round), `grossCost`,
`discountPercent`. Everything else is as in ADR 0008.

### Network: audits

| Call | Result |
|---|---|
| `POST /api/network/audits` `{ "from": "DXB", "to": "LHR" }` | `202` `{ auditId, status, cost }`; `from` must be an ACTIVE hub of the player |
| `GET /api/network/audits?from=&to=` | `200` `[ Audit ]`, newest first |
| `GET /api/network/audits/{id}` | `200` `Audit`, own only, else `404` |

`Audit` = `{ auditId, from, to, status, cost, cancelReason, requestedAt, completedAt, result }` with
`status` `PENDING_PAYMENT | COMPLETED | CANCELLED`; `result` is null until COMPLETED, then
`{ distanceKm, routeCategory, trafficStars, taxPerFlight, demandEconomy, demandBusiness,
demandFirst, grossPrice, discountPercent, price }` (demand is passengers per game week, each way,
whole numbers).

### Network: errors (ProblemDetail `code`, same property as today)

New: `network.hub_required` 409 (origin is not an ACTIVE hub of the player), `network.too_close`
400 (distance under 100 km), `network.hub_exists` 409, `network.hub_not_found` 404,
`network.audit_not_found` 404. Existing codes keep their meaning.

### Network: events

New topic `network.hub.events.v1`, key `playerId`, `eventVersion` 1:

| Event type | Payload |
|---|---|
| `network.HubOpened` | `hubId`, `playerId`, `iata`, `latitude`, `longitude`, `runwayCategory`, `free`, `price` |
| `network.HubPurchaseCancelled` | `hubId`, `playerId`, `iata`, `reason` (`wallet.insufficient_funds` or `network.payment_timeout`) |

On `network.route.events.v1` (additive): `RouteOpeningRequested` and `RouteOpened` gain `hubId`;
`RouteOpeningRequested` also gains `grossCost` and `discountPercent`. Audits publish no events.
Wallet reasons: `hub.purchase`, `route.audit`, `route.open`; refunds `hub.refund`, `audit.refund`.

### Home (additive)

`GET /api/home/me` gains `"hubs": [ { hubId, iata, latitude, longitude } ]` (empty array until the
first `HubOpened`). The frontend treats an empty list as "choose your first hub".

## Domain notes for the network agent

- **Hub** aggregate: id, player id, airport snapshot (code, name, city, country, coordinates,
  runway category, passengers, tax), status, price, free flag, `routesOpened` counter, debit request
  id. Same guards as `Route`: confirm or reject by request id, idempotent, `PESSIMISTIC_WRITE`,
  timeout job, late-debit refund.
- **Route** gets `hubId`, `grossCost`, `discountPercent`; opening a route increments the hub's
  `routesOpened` under the hub lock (a route cancelled for payment reasons gives the step back).
  Old rows keep null `hubId` and are not backfilled (record this in the ADR).
- **RouteAudit** aggregate: same saga, result computed from the airport snapshots (World ACL,
  cached) when payment is confirmed.
- Pure domain services with unit tests: hub pricing, discount curve, route gross price, traffic
  stars (also in World), demand estimator, minimum distance.
- Airport data comes only through the World ACL; never read World tables.

## Frontend experience (Agent 3)

1. **First hub.** If Home has no hubs, show a clear call to action ("Choose your first hub, it is
   free"). The Network page shows "You need a hub first" with the same link until then.
2. **Airport browser** (shared component, two modes): step 1 continents with counts, step 2
   countries with airport counts, step 3 the country's airports as a table: name and IATA, city,
   yearly passengers with traffic stars, runway category, distance from the chosen hub, tax per
   flight, and (route mode) the price with its discount badge or (hub mode) the hub price. Sort
   by passengers or distance. Airports closer than 100 km or the hub itself are disabled with the
   reason shown. Breadcrumbs let the player go back a step.
3. **Route flow** (`/network/new`): pick the hub (if more than one), browse to a destination, open
   a panel with the airport details. "Audit this route" shows its cost; after payment the results
   appear (stars, tax, demand per class, route category). "Open route" shows the net price, the
   gross price struck through, the discount percent and a note that the discount shrinks with
   each route opened at this hub (and what the next discount will be). Poll payment status like
   the existing page.
4. **Hubs page** (`/hubs`): list with airport, yearly passengers, accepted categories, tax,
   routes, total km; "Buy another hub" uses the browser in hub mode with the hub price quote.
5. Keep every existing page working. Own look, keyboard accessible, mobile width.

## Tests (local, no Docker)

- **Domain unit tests**: each pricing function and its boundaries (discount at n = 0, 1, many,
  floor at 0; star thresholds; hub price with 0, 1, 2 hubs; minimum distance 99 and 100 km;
  demand split sums to the total), hub and audit state machines, saga guards.
- **Application tests with in-memory fakes**: free first hub, paid second hub, rejection,
  timeout, late debit refund, route needs a hub, audit paid then completed, discount shrinks per
  route and is not restored by closing.
- **Web-slice and listener tests**, **ArchitectureTests**, frontend Vitest (no network).
- **Testcontainers integration tests**: written, but not run locally; GitHub Actions runs them.

## Building it with three agents in parallel

| Agent | Branch | Owns |
|---|---|---|
| **1: world data + Home hubs** | `feat/world-markets-home-hubs` | world-service data and API, `home-view-service` hubs projection and Home field, ADR 0014 |
| **2: network** | `feat/network-hubs-audits` | everything in network-service, ADR 0015, network rows in ARCHITECTURE.md |
| **3: frontend** | `feat/hubs-ui` | `frontend/web` only, ADR 0016 |

The integrator merges 1, 2, 3, runs the fast checks, compares the contract field by field, and
adds the end-to-end job to GitHub Actions. No agent runs `docker compose` locally.

## Out of scope

Selling or moving hubs, hub limits, staff and agency workers, taxes charged to the player,
research that lowers audit costs, the Finder and Expansion maps, per-hub aircraft limits,
lease or delivery delay, airline name and logo, any change to fleet-service, wallet-service or
the gateway (its routes already proxy `/api/world/**` and `/api/network/**`).
