# ADR 0015: Network hubs, paid route audits and subsidised route prices

- Status: accepted
- Date: 2026-12-12
- Implements: the network part of the round 4 brief (`hubs-route-buying-brief.md`, "Frozen
  contract" and "Domain notes"), on top of [ADR 0008](0008-network-context.md) (routes and the
  wallet saga), [ADR 0005](0005-world-context.md) (airports), [ADR 0006](0006-wallet-credit-debit.md)
  (wallet requests) and [ADR 0001](0001-pessimistic-locking.md) (locking). World's new airport fields
  are ADR 0014; the frontend is ADR 0016.

## Purpose

Routes now start at a **hub**, an airport the player owns. The first hub is free; later hubs are
bought through the same wallet saga as a route. A player can pay for an **audit** of a possible
route before buying it. Route prices carry a **discount** that shrinks with every route opened at
the hub, which makes a new hub worth buying.

## Ubiquitous language (added)

- **Hub**: an airport a player owns; every new route starts at one of the player's `ACTIVE` hubs.
- **Hub price**: what buying a hub costs (zero for the first hub).
- **Accepted category**: the aircraft categories a hub takes, `1..runwayCategory`.
- **Gross price**: a route's price before the discount, ADR 0008's rule `50,000 + 100 × km`.
- **Discount**: the percentage taken off the gross price; shrinks with each route opened at the hub.
- **Route quote**: distance, gross price, discount, price, routes opened at the hub, next discount.
- **Audit** (`RouteAudit`): a paid look at a possible route from a hub; its result is a snapshot.
- **Traffic stars**: 1–5, World's rating of an airport's yearly passengers (ADR 0014).
- **Tax per flight**: an airport's tax per departure in whole CASH units (World, ADR 0014).

## Numbers (all in configuration, `app.network.*`)

| Rule | Formula | Defaults | Config keys |
|---|---|---|---|
| Hub price | `(base + perPassenger × annualPassengers) × (1 + perOwnedHub × hubsOwned)`, rounded half up to whole CASH | base 100,000; perPassenger 0.01; perOwnedHub 0.5 | `hubs.pricing.base`, `hubs.pricing.per-passenger`, `hubs.pricing.per-owned-hub` |
| First hub | free (price 0), `ACTIVE` at once, no wallet request | – | – |
| Gross route price | `base + perKm × distanceKm` (ADR 0008, unchanged) | 50,000 + 100/km | `pricing.base`, `pricing.per-km` |
| Discount | `max(minPercent, round(startPercent × decay^n))`, round half up, `n` = routes opened at the hub | 70 %, 0.85, floor 0 | `discount.start-percent`, `discount.decay`, `discount.min-percent` |
| Net route price | `gross − floor(gross × discount / 100)` (the player pays any fraction) | – | – |
| Minimum route distance | `distanceKm ≥ minimum`, else `network.too_close` | 100 km | `minimum-distance-km` |
| Audit fee | `costPerStar × trafficStars(destination)` | 10,000 | `audits.cost-per-star` |
| Weekly demand (audit) | `total = round(factor × sqrt(paxA × paxB) / (distanceKm / 1000 + 1))`; business = `floor(total × 15 %)`, first = `floor(total × 5 %)`, economy = the rest | factor 0.001; 80 / 15 / 5 | `demand.weekly-factor`, `demand.economy-percent`, `demand.business-percent`, `demand.first-percent` |
| Route category (audit) | `min(origin.runwayCategory, destination.runwayCategory)` (fits ADR 0011) | – | – |
| Payment timeout | as ADR 0008, now also for hubs and audits | 10 min | `payment-timeout` |

`hubsOwned` counts the player's hubs that are `PENDING_PAYMENT` or `ACTIVE`, so two purchases sent
at the same time cannot both get the lower price. Discount curve with the defaults: n = 0 → 70 %,
1 → 60 %, 2 → 51 %, 3 → 43 %, 4 → 37 %, 5 → 31 %, 10 → 14 %, 20 → 3 %, 30 → 1 %, 31 and later → 0 %.
Examples: DXB (about 87 M passengers) as a first hub is free and as a second hub costs
`(100,000 + 870,000) × 1.5 = 1,455,000`; DXB–LHR (5,497 km) grosses 599,700 and costs 179,910
as the first route of a hub. The demand factor gives DXB–LHR about 12,840 passengers a week each way.
The demand formula is a placeholder: phase 7 (operations) takes demand over, and `DemandEstimator`
moves with it.

Validation at startup: discount start 0..99 (a 100 % discount would make a zero debit, which the
wallet refuses), `0 ≤ minPercent ≤ startPercent`, `0 < decay ≤ 1`, demand percentages sum to 100,
hub base and audit cost per star above zero.

## Aggregate `Hub`

Fields: `id`, `playerId`, `airport` (an `AirportProfile` snapshot copied from World when bought:
IATA, name, city, country code and name, continent, coordinates, runway category, yearly passengers,
traffic stars, tax per flight), `price`, `free`, `debitRequestId` (null when free), `status`,
`cancelReason`, `refundRequestId`, `requestedAt`, `activeAt`, `cancelledAt`.

```
openFree ──────────────────────────────► ACTIVE
requestPurchase ─► PENDING_PAYMENT ──confirmPayment──► ACTIVE
                          ├──rejectPayment(code)─────► CANCELLED
                          └──timeout─────────────────► CANCELLED (network.payment_timeout)
```

Same guards as `Route`: confirm/reject only with the hub's own request id; a repeat is a no-op; a
`WalletDebited` after the timeout leaves the hub `CANCELLED` and sends a refund once
(`wallet.CreditRequested`, new request id, reason `hub.refund`). A hub never leaves `ACTIVE` (selling
and moving hubs are out of scope).

Uniqueness: at most one `PENDING_PAYMENT` or `ACTIVE` hub per player and airport
(`network.hub_exists`) and at most one free hub per player. Buying takes a transaction-scoped
advisory lock on `network.hub.player:<playerId>` before counting and checking, so the "first hub is
free" decision, the `hubsOwned` count and the airport check are serialised per player. Partial
unique indexes are the backstop (`ux_hub_open_airport`, `ux_hub_free`).

## Routes start at a hub

`POST /api/network/routes {from, to}`:

1. `from` and `to` are validated and must differ; the player's `ACTIVE` hub at `from` is looked up
   (`409 network.hub_required` if there is none). The origin's snapshot is the hub's; only `to` is
   looked up in World, before any transaction (ADR 0001 rule 3).
2. In one transaction: the hub row `PESSIMISTIC_WRITE` (and re-checked `ACTIVE`), then the pair
   advisory lock and check (ADR 0008), then `n` = routes opened at the hub, then
   `Route.request(...)`: distance, minimum distance (`400 network.too_close`), gross price,
   discount, net price; outbox `network.RouteOpeningRequested` + `wallet.DebitRequested` (net price,
   reason `route.open`).

**`n` is derived, not stored.** "Routes opened at the hub" is the number of the hub's routes in
`PENDING_PAYMENT`, `ACTIVE` or `CLOSED`. Closing a route keeps it counted (closing never restores
the discount); a route cancelled for payment (rejected or timed out) stops counting, which is "gives
its step back". Two simultaneous requests at one hub are serialised by the hub row lock, and the
second one counts the first one's pending route, so they get different discounts. Lock order is
always hub row → pair lock; no other use case locks a hub row and then a route.

`GET /api/network/routes/quote?from=&to=` runs the same checks without locks and returns the route
quote. The price shown is the price charged unless another route at the same hub is requested in
between; the charge is always computed again under the hub lock.

Routes requested before this change keep `hub_id` null: **no backfill** (they were not bought from a
hub). Their `gross_cost` and `discount_percent` are backfilled to `opening_cost` and 0, which is
what they were charged. The columns stay nullable so the previous app version can still insert
during a rolling deploy; the mapper reads null as "gross = cost, 0 %". Old routes never count
towards any hub's `n`.

## Aggregate `RouteAudit`

Fields: `id`, `playerId`, `hubId`, `origin` and `destination` (`AirportMarket` snapshots: IATA,
coordinates, runway category, yearly passengers, traffic stars, tax per flight), `distanceKm`,
`cost`, `debitRequestId`, `status`, `cancelReason`, `refundRequestId`, `requestedAt`, `completedAt`,
`cancelledAt`, `result`.

```
request ─► PENDING_PAYMENT ──confirmPayment──► COMPLETED (result computed)
                 ├──rejectPayment(code)──────► CANCELLED
                 └──timeout──────────────────► CANCELLED (network.payment_timeout)
```

`POST /api/network/audits {from, to}` needs an `ACTIVE` hub at `from` and the same airport rules as
a route (different airports, at least 100 km). Fee: `10,000 × trafficStars(to)`, debit reason
`route.audit`, late-debit refund reason `audit.refund`. Repeating an audit costs again.

**The result is computed when the payment is confirmed, from the snapshots taken at request
time**, not by calling World again: the wallet answer arrives on a Kafka listener thread, where there
is no caller token to forward to world-service (ADR 0008, "Consequences"). The snapshots come from
the World ACL (cached) during the player's request. At confirmation the audit computes: distance,
route category, the destination's traffic stars and tax per flight, weekly demand per class each
way (`DemandEstimator`), and the route quote at that moment (gross, discount and price with the
hub's `n` at confirmation). Audits publish no integration events, only wallet commands.

## World anti-corruption layer

`AirportCatalogue.findByIata` now returns an `AirportProfile`. The ACL reads the frozen additive
fields of World's `AirportResponse` (`countryName`, `continent`, `annualPassengers`, `trafficStars`,
`taxPerFlight`) plus the existing `name`, `city`, `countryCode`, `runwayCategory`. It is written
against the contract (World adds the fields in parallel, ADR 0014); tests use a stub. A missing or
invalid number (`annualPassengers < 0`, `trafficStars` outside 1..5, `runwayCategory` outside 1..10,
`taxPerFlight < 0`) means World is not usable: `503 network.airports_unavailable`. `countryName`
and `continent` are optional (kept when present, not used in any rule). Caching as before.

## HTTP API (added and changed)

| Method | Path | Result |
|---|---|---|
| `GET` | `/api/network/hubs` | `200 [Hub]`, oldest first (the first hub first), every status |
| `GET` | `/api/network/hubs/quote?iata=` | `200 {iata, price, free, hubsOwned}` |
| `GET` | `/api/network/hubs/{id}` | `200 Hub`; unknown or another player's: `404 network.hub_not_found` (**added**) |
| `POST` | `/api/network/hubs` `{iata}` | `202 {hubId, status, price}`; `status` `ACTIVE` at once when free |
| `GET` | `/api/network/routes/quote?from=&to=` | `200 {from, to, distanceKm, grossPrice, discountPercent, price, routesOpenedAtHub, nextDiscountPercent}` |
| `POST` | `/api/network/routes` | `202 {routeId, status, cost, grossCost, discountPercent}` |
| `GET` | `/api/network/routes[/{id}]` | as ADR 0008 plus `hubId` (null for old routes), `grossCost`, `discountPercent` |
| `POST` | `/api/network/audits` `{from, to}` | `202 {auditId, status, cost}` |
| `GET` | `/api/network/audits?from=&to=` | `200 [Audit]`, newest first; both filters optional |
| `GET` | `/api/network/audits/{id}` | `200 Audit`; unknown or another player's: `404 network.audit_not_found` |

`Hub` = `{hubId, iata, name, city, countryCode, status, price, free, runwayCategory,
annualPassengers, taxPerFlight, routeCount, totalRouteKm, cancelReason, requestedAt, activeAt}`;
`routeCount` and `totalRouteKm` count the hub's `ACTIVE` routes. `Audit` = `{auditId, from, to,
status, cost, cancelReason, requestedAt, completedAt, result}`, `result` = `{distanceKm,
routeCategory, trafficStars, taxPerFlight, demandEconomy, demandBusiness, demandFirst, grossPrice,
discountPercent, price}` or null until `COMPLETED`.

New errors: `network.hub_required` 409, `network.too_close` 400, `network.hub_exists` 409,
`network.hub_not_found` 404, `network.audit_not_found` 404. A missing query parameter is
`400 request.invalid`. Existing codes keep their meaning.

## Events

New topic **`network.hub.events.v1`**, key `playerId`, `eventVersion` 1, envelope `aggregateType`
`Hub`, `aggregateId` = `playerId` (as routes do):

| Event | Payload record | Fields |
|---|---|---|
| `network.HubOpened` | `HubOpenedPayloadV1` | `hubId`, `playerId`, `iata`, `latitude`, `longitude`, `runwayCategory`, `free`, `price` |
| `network.HubPurchaseCancelled` | `HubPurchaseCancelledPayloadV1` | `hubId`, `playerId`, `iata`, `reason` (`wallet.insufficient_funds`, `network.payment_timeout`) |

Additive on `network.route.events.v1` (version stays 1): `RouteOpeningRequested` gains `hubId`,
`grossCost`, `discountPercent`; `RouteOpened` gains `hubId` (null for a route requested before this
change and paid after it). fleet-service and home-view-service read these payloads with
`ignoreUnknown = true`, so the new fields do not affect them.

Wallet requests (`wallet.wallet.commands.v1`): debits `hub.purchase`, `route.audit`, `route.open`;
credits (late-payment refunds) `hub.refund`, `audit.refund`, `route.refund`. The wallet-answer
listener finds the route, hub or audit by `debit_request_id` (`PESSIMISTIC_WRITE`), one aggregate per
transaction.

## Storage

- `V2__create_hub.sql`: `hub` with the airport snapshot, unique indexes on debit and refund request
  ids, `ux_hub_open_airport (player_id, iata) WHERE status IN ('PENDING_PAYMENT','ACTIVE')`,
  `ux_hub_free (player_id) WHERE free`, and the pending-payment index.
- `V3__add_route_hub_and_pricing.sql`: nullable `route.hub_id` (FK to `hub`), `gross_cost`,
  `discount_percent`; backfill of the last two for existing rows; index `(hub_id, status)`.
- `V4__create_route_audit.sql`: `route_audit` with both snapshots, the fee, the saga columns and the
  result columns (all null until `COMPLETED`, enforced by a check).

## Differences from the brief

1. **No stored `routesOpened` counter on `Hub`.** The domain notes give the hub a counter that
   opening a route increments and a payment cancellation decrements. That would change two
   aggregates (route and hub) in one transaction and, for the cancellation, lock route then hub
   while opening locks hub then route (deadlock risk). The count is derived from the hub's routes
   instead (above): same numbers, same "closing keeps it, payment cancel gives it back", and the
   hub row is still taken with `PESSIMISTIC_WRITE` to serialise route requests per hub.
2. **The audit result uses the snapshots taken at request time** (from the World ACL, cached), not
   a World call at confirmation, because the confirmation runs without a caller token (above).
3. **`GET /api/network/hubs/{id}` added** (additive): one hub, own only; it is where
   `network.hub_not_found` is used, and the frontend can poll a pending purchase with it.
4. **Audits obey the route rules**: different airports (`network.same_airport`) and at least 100 km
   (`network.too_close`); an audit of a route that cannot be opened would be money for nothing.
5. **`GET /api/network/routes/quote`** answers `409 network.hub_required` and `400 network.too_close`
   like the purchase, and `GET /api/network/hubs/quote` answers for an airport the player already
   owns (no error; buying it then is `409 network.hub_exists`).
6. `hubsOwned` (quote and price) counts `PENDING_PAYMENT` hubs too (see Numbers).
7. Old routes get `gross_cost = opening_cost` and `discount_percent = 0` (accurate, not invented);
   `hub_id` stays null as the brief says.
8. Traffic stars and tax per flight are taken from World as they are; network-service does not
   compute them again (the brief lists a stars function "also in World"; one source of truth is
   safer, and the frozen contract delivers both numbers).

## Consequences

- A hub cannot be sold, so a player's free hub is permanent; the `ux_hub_free` index never blocks a
  legitimate purchase.
- An audit's result can differ from a later quote: it is a snapshot, as the brief says.
- `DemandEstimator` is a placeholder with a made-up scale; phase 7 replaces it and owns demand.
- A late payment for a hub or an audit is refunded like a route's (logged at WARN).
- Before the first hub, `POST /api/network/routes` fails with `network.hub_required` for every
  player, including players who opened routes before this change: they must choose a (free) hub.
  Their old routes keep working (closing, display, fleet assignment).

## Amendment (round 7, [ADR 0023](0023-operations-upstream-and-home.md))

- **The network audit endpoints are deprecated.** Market studies (audit and simulation) move to
  Operations (`POST /api/operations/audits`, ADR 0017), whose demand model replaces the
  `DemandEstimator` placeholder. Every `/api/network/audits` answer carries `Deprecation: true` and
  `Link: </api/operations/audits>; rel="successor-version"`. The endpoints keep working, including
  `POST` (no behaviour change, so a client mid-deploy does not break); clients use them only to read
  old audits. Removal is a later round. The audit saga, its timeout and refund are unchanged.
