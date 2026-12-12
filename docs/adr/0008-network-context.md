# ADR 0008: Network context (network-service): routes and the payment saga

- Status: accepted
- Date: 2026-12-11
- Implements: [brief](../next/network-service-brief.md) (phase 5b), using [ADR 0005](0005-world-context.md)
  (airports) and [ADR 0006](0006-wallet-credit-debit.md) (wallet requests)

## Purpose

The Network context (Core) owns a player's **routes**: connections between two airports of the
game world. Opening a route costs cash, paid through a choreographed saga with the Wallet context.
Active routes are drawn as arcs on the Home screen globe.

## Ubiquitous language

- **Route**: a connection between two airports owned by a player (the airline owner until the
  Airline aggregate exists, ADR 0002). Identified by `RouteId` (UUID).
- **Airport pair**: the two airports of a route, **unordered**: DXB–LHR and LHR–DXB are the same pair.
- **Opening cost**: the cash a route costs to open, from the pricing rule.
- **Debit request**: the `requestId` network-service sends to the wallet with `wallet.DebitRequested`.
- **Refund request**: the `requestId` of a compensating `wallet.CreditRequested` (late payment, below).

## Aggregate `Route`

Fields as in the brief: `id`, `playerId`, `origin` and `destination` (`AirportRef` = `Iata` +
`Coordinates`, a snapshot copied from world-service when opening and never re-read), `distanceKm`,
`openingCost` (`Money(CASH, amount)`), `debitRequestId`, `status`, `requestedAt`, `openedAt`,
`closedAt`. Added: `cancelReason` and `cancelledAt` (the HTTP contract returns `cancelReason`) and
`refundRequestId` (see "Late payment").

```
PENDING_PAYMENT ──confirmPayment──► ACTIVE ──close──► CLOSED
       │
       ├──rejectPayment(code)─────► CANCELLED   (reason = wallet rejection code)
       └──timeout─────────────────► CANCELLED   (reason = network.payment_timeout)
```

Invariants (each has a domain unit test):

- `origin != destination` (`network.same_airport`).
- At most one `PENDING_PAYMENT` or `ACTIVE` route per player per unordered airport pair
  (`network.route_exists`). Guarded by a transaction-scoped advisory lock on
  `network.route.pair:<playerId>:<pair>` taken before the check (ADR 0001), plus a partial unique
  index `(player_id, pair_first, pair_second) WHERE status IN ('PENDING_PAYMENT','ACTIVE')` as the
  backstop (its violation is translated into the same domain exception). A cancelled or closed
  route does not block opening the pair again.
- `confirmPayment(requestId)` and `rejectPayment(requestId, code)` need the route's own debit
  request id. They change state only from `PENDING_PAYMENT`; a repeat in the state they lead to is a
  no-op.
- `close()` only from `ACTIVE` (`network.route_not_active`).

Distance is the great-circle (haversine) distance on a sphere of radius 6,371 km, rounded to the
nearest whole km; it is computed in the domain (`Coordinates.distanceKmTo`).

### Pricing rule

`opening cost = base + perKm × distanceKm`, whole CASH units (distance is already whole km, so the
product is exact; overflow is an invariant violation). Both numbers are configuration,
`app.network.pricing.base` and `app.network.pricing.per-km`, defaults **50,000** and **100**. The
rule is a domain value object (`PricingRule`) with unit tests. Example: DXB–LHR ≈ 5,500 km →
50,000 + 550,000 ≈ 600,000 CASH; a new wallet starts with 5,000,000 (ADR 0003).

### Domain events

| Domain event | Integration message |
|---|---|
| `RouteOpeningRequested` | `network.RouteOpeningRequested` on `network.route.events.v1` |
| `RoutePaymentRequested` | `wallet.DebitRequested` on `wallet.wallet.commands.v1` |
| `RouteOpened` | `network.RouteOpened` on `network.route.events.v1` |
| `RouteOpeningCancelled` | `network.RouteOpeningCancelled` on `network.route.events.v1` |
| `RouteRefundRequested` | `wallet.CreditRequested` on `wallet.wallet.commands.v1` |
| `RouteClosed` | `network.RouteClosed` on `network.route.events.v1` |

The two wallet commands are separate domain events (not a second mapping of
`RouteOpeningRequested`) so every domain event maps to exactly one outbox row with its own id.
Both rows of a request are written by `Route.request(...)` in one transaction and one aggregate:
the command is a message, not a second aggregate.

## The saga

As in the brief:

1. `POST /api/network/routes {from, to}`: both IATA codes are validated and must differ (`400`),
   then both airports are looked up in world-service **before** the transaction starts (no remote
   call while holding a lock, ADR 0001), `404 network.airport_not_found` if unknown.
2. In one transaction: advisory lock on the pair, uniqueness check, `Route.request(...)`, insert,
   outbox `network.RouteOpeningRequested` + `wallet.DebitRequested` (`requestId` = the route's
   debit request id, `CASH`, amount = cost, reason `route.open`). Answer `202 {routeId, status, cost}`.
3. The listener on `wallet.wallet.events.v1` (group `network-service`, DLT
   `wallet.wallet.events.v1.network-service.dlt`) handles `wallet.WalletDebited` → `ACTIVE` +
   `network.RouteOpened`, and `wallet.WalletDebitRejected` → `CANCELLED` +
   `network.RouteOpeningCancelled` (reason = `rejectionCode`). It ignores every other event type
   (including `WalletCredited`, the answer to a refund) and answers whose `requestId` belongs to no
   route (other askers) or to another player's route. The route is loaded by `debit_request_id`
   (unique index) with `PESSIMISTIC_WRITE`. Idempotency: inbox by `eventId`, plus the state guards
   (wallet re-publishes stored answers with a new `eventId`, ADR 0006).

All network events and wallet commands are keyed by `playerId`, so one player's route events and
wallet answers share a partition and stay in order.

### Timeout

A wallet command can be dead-lettered (e.g. the wallet is not open yet, ADR 0006 section 5); then
no answer ever comes. A scheduled job (`app.network.payment-timeout`, default **10 minutes**;
checked every `app.network.payment-timeout-check-interval`, default 30 s) cancels routes still
`PENDING_PAYMENT` after the timeout with reason **`network.payment_timeout`**. It lists overdue
route ids without locking, then cancels each in its own transaction under `PESSIMISTIC_WRITE`,
re-checking status and age under the lock, so several replicas can run it at once.

### Late payment (compensation)

A `WalletDebited` for a route already `CANCELLED` (it timed out, then the debit was applied after
all) means money was taken for nothing. The route stays `CANCELLED`; the service logs a **WARN**
and `Route.confirmPayment` records `RouteRefundRequested`, sent as **`wallet.CreditRequested`**
with a **new `requestId`**, the same amount and reason **`route.refund`**. The refund request id is
stored on the route (`refund_request_id`), so a repeated late `WalletDebited` (redelivery, or the
wallet re-publishing its stored answer) never refunds twice. The answer (`WalletCredited`) is not
tracked: the wallet guarantees it is applied once per request id.

### Closing

`DELETE /api/network/routes/{id}` closes an `ACTIVE` route (`network.RouteClosed`). **No refund in
5b**: the opening cost is spent. A cancelled route never cost anything (or was refunded above).

## Airports from world-service (anti-corruption layer)

Output port `AirportCatalogue.findByIata(Iata)` → `Optional<AirportRef>`. Adapter
`adapter.out.world` is a synchronous HTTP client (`RestClient`) for `GET /api/world/airports/{iata}`
(base URL `app.network.world-url`, env `WORLD_SERVICE_URL`) that maps world's JSON into the
network's own `AirportRef`. Synchronous is allowed: it is a query, and opening a route with an
unknown airport must fail at once (ARCHITECTURE.md section 2, rule 4).

- **Auth: forward the caller's JWT.** The adapter reads the validated token of the current request
  from the security context and sends it as `Authorization: Bearer …`. No service token exists yet
  and world-service requires a valid one; the call only ever happens inside a player's request.
- **Cache for the process lifetime.** Airports are reference data that change only by migration.
  Found airports are cached in memory per IATA code; "not found" is not cached (a later migration
  may add the airport). A restart picks up corrections.
- world `404` → `Optional.empty()` → `404 network.airport_not_found`. Any other failure (world down,
  timeout, 5xx) → `503 network.airports_unavailable`.
- Coordinates are copied onto the route, so reads and events never need world-service again.

This adapter is the one place outside `adapter.in.web` allowed to use Spring's HTTP client types;
`ArchitectureTest` allows `adapter.out.world` explicitly.

## HTTP API

| Method | Path | Result |
|---|---|---|
| `POST` | `/api/network/routes` `{ "from": "DXB", "to": "LHR" }` | `202 {routeId, status, cost}` |
| `GET` | `/api/network/routes` | `[{routeId, from, to, status, cost, distanceKm, cancelReason, requestedAt, openedAt}]`, newest first, every status |
| `GET` | `/api/network/routes/{id}` | one route, same shape; another player's or unknown id → `404` |
| `DELETE` | `/api/network/routes/{id}` | `204`; closes an `ACTIVE` route |

`status`: `PENDING_PAYMENT | ACTIVE | CANCELLED | CLOSED`. `playerId` comes only from the JWT `sub`.
Lower-case IATA codes are accepted. Errors are `ProblemDetail` with `code`:
`network.same_airport` 400, `network.invalid_iata` 400, `request.invalid` 400 (missing field,
malformed body), `network.airport_not_found` 404, `network.route_not_found` 404,
`network.route_exists` 409, `network.route_not_active` 409, `network.airports_unavailable` 503.

## Events (ARCHITECTURE.md section 7)

All on `network.route.events.v1` (3 partitions in dev), key `playerId`, `eventVersion` 1, payload
records in `adapter.out.messaging`:

| Event | Payload |
|---|---|
| `network.RouteOpeningRequested` | `routeId`, `playerId`, `from`, `to`, `cost` (CASH units), `requestId` |
| `network.RouteOpened` | `routeId`, `playerId`, `from`, `to`, `fromLat`, `fromLon`, `toLat`, `toLon`, `distanceKm` |
| `network.RouteOpeningCancelled` | `routeId`, `playerId`, `reason` (`wallet.insufficient_funds`, `network.payment_timeout`) |
| `network.RouteClosed` | `routeId`, `playerId` |

Sends `wallet.DebitRequested` v1 (reason `route.open`) and `wallet.CreditRequested` v1 (reason
`route.refund`) to `wallet.wallet.commands.v1` through its own outbox (envelope
`aggregateType` = `Wallet`, `aggregateId` = `playerId`).

## Storage

Own schema `network` (`spring.flyway.schemas=network`, JDBC `currentSchema=network`), port 8086.
`V1` creates `route`, `outbox_event` and `processed_event`.

## Differences from the brief

1. Added route fields `cancelReason`, `cancelledAt`, `refundRequestId` (the brief's field table had
   none of them; the HTTP contract needs `cancelReason`, the refund needs the id).
2. The wallet commands are their own domain events (`RoutePaymentRequested`, `RouteRefundRequested`)
   instead of being implied by `RouteOpeningRequested`.
3. New error codes beyond the brief's list: `network.invalid_iata` (400), `network.airports_unavailable`
   (503), `request.invalid` (400, as in the other services). Additive.
4. `ArchitectureTest` allows Spring HTTP client types in `adapter.out.world`.
5. A wallet answer whose `requestId` matches a route of **another** player is ignored like an
   unknown request id.

## Consequences

- A debit that is dead-lettered and later replayed by hand after the timeout triggers a refund:
  the player ends with the money and no route, which is the safe side.
- Late payments are visible only in logs (WARN) and as `wallet.CreditRequested` with reason
  `route.refund`; there is no metric yet.
- The airport cache never expires: renaming or moving an airport needs a restart of
  network-service. Routes keep their snapshot regardless.
- The world call depends on the caller's token, so it cannot be made from a background job. If one
  ever needs airports, add a service token (new ADR).
- Out of scope for 5b: aircraft, schedules, demand, hubs/Airline, refunds on close, `PlayerRankChanged`.

## Amendment (round 7, [ADR 0023](0023-operations-upstream-and-home.md))

- `network.RouteOpened` v1 gains `fromMarketSize` and `toMarketSize` (int 1..10, additive, left out
  when unknown). They are World's market sizes of the two airports, read through the ACL **before**
  the transaction (both airports are now looked up when a route is opened; the origin only for its
  size), stored on the route when it is requested (`V7`, nullable, no backfill) and published when it
  opens. Routes requested before round 7 publish the round 6 shape.
- The ACL accepts a World answer without `marketSize` (an older World): the size is then unknown.
