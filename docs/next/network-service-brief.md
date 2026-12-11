# Brief: network-service (phase 5b)

> Status: **implemented, see [ADR 0008](../adr/0008-network-context.md).** This was the starting point for the agent that built phase
> 5b. Read `ARCHITECTURE.md` (sections 3, 5, 6, 7, 12 and 13), ADR 0005 (world) and ADR 0006
> (wallet credit/debit) first. Write ADR 0008 (network context) as your first commit and record
> any decision that differs from this brief there.

## Goal

A player opens a **Route** between two **airports**. Opening costs **cash**, paid through a
choreographed saga with the Wallet context. Active routes appear as arcs on the Home screen globe
(`routes` in `GET /api/home/me`).

## Service

| Item | Value |
|---|---|
| Service | `services/network-service`, package `com.airlinemanager.network` |
| Port | 8086 |
| Schema | `network` (`currentSchema=network` on the JDBC URL) |
| Gateway | `/api/network/**` → network-service |
| Topic it owns | `network.route.events.v1` (3 partitions in dev), key `playerId` |
| Consumes | `wallet.wallet.events.v1` (consumer group `network-service`) |
| Sends | `wallet.DebitRequested` v1 to `wallet.wallet.commands.v1`, through its own outbox |

Key everything by `playerId`, not `routeId`: all of one player's route events and wallet answers
then share a partition and arrive in order. Checklist from ARCHITECTURE.md section 12 applies
(`settings.gradle.kts`, `docker-compose.yml`, gateway route, `outbox_event` + `processed_event` in
`V1`, `ArchitectureTest`).

## Domain model

**Aggregate `Route`** (`RouteId`, UUID), referencing others by id only:

| Field | Type | Notes |
|---|---|---|
| `id` | `RouteId` | |
| `playerId` | `PlayerId` | owner (= airline owner until Airline exists, ADR 0002) |
| `origin`, `destination` | `AirportRef` (value object: `Iata` + `Coordinates`) | snapshot taken when opening; never re-read |
| `distanceKm` | `long` | great-circle distance, computed in the domain |
| `openingCost` | `Money(CASH, amount)` | from a pricing rule in the domain (e.g. base + per km) |
| `debitRequestId` | `RequestId` | the `requestId` sent to the wallet |
| `status` | `PENDING_PAYMENT` → `ACTIVE` or `CANCELLED`; `ACTIVE` → `CLOSED` | |
| `requestedAt`, `openedAt`, `closedAt` | `Instant` | |

Invariants (each with a domain unit test):

- `origin != destination`.
- At most one non-closed, non-cancelled route per player per **unordered** airport pair. Guard it
  with an advisory lock on `(playerId, pair)` before the uniqueness check (ADR 0001), plus a
  partial unique index as a backstop.
- `confirmPayment(requestId)` only from `PENDING_PAYMENT` and only with the matching request id;
  a repeat in `ACTIVE` is a no-op (idempotent). Same for `rejectPayment`.
- `close()` only from `ACTIVE`. No refund in 5b (state it in the ADR).

Domain events: `RouteOpeningRequested`, `RouteOpened`, `RouteOpeningCancelled`, `RouteClosed`.

## The saga (choreography with the wallet)

```
Player ── POST /api/network/routes {from, to} ──► network-service
   1. look up both airports (world-service, ACL)  → 404/400 if unknown
   2. Route.request(...)  status PENDING_PAYMENT
      outbox: network.RouteOpeningRequested   (network.route.events.v1)
      outbox: wallet.DebitRequested           (wallet.wallet.commands.v1,
              requestId = route.debitRequestId, currency CASH, amount = cost, reason "route.open")
   ◄── 202 Accepted { routeId, status: PENDING_PAYMENT }

wallet-service ── wallet.WalletDebited | wallet.WalletDebitRejected (requestId) ──► network-service
   3a. WalletDebited       → route.confirmPayment → ACTIVE    → outbox network.RouteOpened
   3b. WalletDebitRejected → route.rejectPayment  → CANCELLED → outbox network.RouteOpeningCancelled
                                                              (reason: rejectionCode)
```

Notes:

- Steps 2's two outbox rows belong to **one** transaction and one aggregate: the command is a
  message, not a second aggregate. This is the only allowed way to "call" the wallet.
- The wallet events listener ignores event types other than `WalletDebited` / `WalletDebitRejected`
  and any `requestId` it does not know (other askers, future rewards). Look the route up by
  `debit_request_id` (unique index) with `PESSIMISTIC_WRITE`.
- Idempotency: inbox by `eventId`, plus the state guards above (wallet re-publishes stored answers
  with a new `eventId`, ADR 0006 section 3).
- **Timeout:** if the debit is dead-lettered (e.g. wallet not open yet), no answer ever comes. A
  scheduled job cancels routes still `PENDING_PAYMENT` after N minutes (config, default 10) with
  reason `network.payment_timeout`. A late `WalletDebited` for a cancelled route is a known gap:
  money taken, route cancelled. For 5b, log it at WARN and send a compensating
  `wallet.CreditRequested` (new `requestId`, reason `route.refund`). Decide and record in ADR 0008.
- The Wallet context never learns the words Route or Network: it only sees `DebitRequested`.

## Airports from world-service

World publishes no airport events (ADR 0005); airports are read-only reference data served at
`GET /api/world/airports` and `GET /api/world/airports/{iata}`.

- Output port `AirportCatalogue` (`application.port.out`) with `findByIata(Iata)`.
- Adapter `adapter.out.world` = synchronous HTTP client with an anti-corruption mapping into the
  network's own `AirportRef`. It forwards the caller's JWT (world requires a token) or uses a
  service token; pick one in the ADR. Cache results (reference data rarely changes).
- Synchronous is allowed here: it is a query, and opening a route with an unknown airport must
  fail immediately (ARCHITECTURE.md section 2, rule 4).
- Coordinates are copied onto the route, so later reads and events never need world-service.

## Integration events (add to ARCHITECTURE.md section 7)

All on `network.route.events.v1`, key `playerId`, `eventVersion` 1, payload records in
`adapter.out.messaging`:

| Event | Payload |
|---|---|
| `network.RouteOpeningRequested` | `routeId`, `playerId`, `from`, `to`, `cost` (CASH units), `requestId` |
| `network.RouteOpened` | `routeId`, `playerId`, `from`, `to`, `fromLat`, `fromLon`, `toLat`, `toLon`, `distanceKm` |
| `network.RouteOpeningCancelled` | `routeId`, `playerId`, `reason` (`wallet.insufficient_funds`, `network.payment_timeout`) |
| `network.RouteClosed` | `routeId`, `playerId` |

Also update the context table: Network consumes `WalletDebited`, `WalletDebitRejected` (not
`PlayerCreated`/`WalletDebited` as the table says today), sends `DebitRequested`.

## Projection into home-view (the globe)

- New migration in home-view-service (next free `V<n>`): table
  `home_route(route_id PK, player_id, from_iata, to_iata, from_lat, from_lon, to_lat, to_lon,
  event_at)` with an index on `player_id`.
- Listener on `network.route.events.v1` (group `home-view-service`, DLT
  `network.route.events.v1.home-view-service.dlt`): `RouteOpened` → insert/upsert,
  `RouteClosed` → delete; other types ignored. Inbox + `event_at` guard as for player/wallet.
- `GET /api/home/me` fills `routes` from `home_route` for the JWT's player: the v1 contract shape
  already has `id`, `from`, `to`, `fromLat`, `fromLon`, `toLat`, `toLon`. No contract change.
- Frontend: `RouteGlobe` already receives `routes`; render arcs. A "New route" form (pick two
  airports from `GET /api/world/airports?q=`) lives in a new `features/network` slice and shows
  `PENDING_PAYMENT` until Home shows the route or the route is cancelled.

## HTTP API (network-service)

| Method | Path | Result |
|---|---|---|
| `POST` | `/api/network/routes` `{ "from": "DXB", "to": "LHR" }` | `202` `{ routeId, status, cost }` |
| `GET` | `/api/network/routes` | the player's routes with status |
| `GET` | `/api/network/routes/{id}` | one route (own routes only; else `404`) |
| `DELETE` | `/api/network/routes/{id}` | close an `ACTIVE` route |

`playerId` comes only from the JWT. Domain errors (`network.same_airport`,
`network.route_exists`, `network.airport_not_found`, `network.route_not_active`) map to
`ProblemDetail`.

## Tests expected

- Domain: every `Route` transition and invariant, distance and pricing.
- Application with in-memory fakes: request → command + event emitted; debited → ACTIVE;
  rejected → CANCELLED; repeated / unknown answers; timeout job.
- Web slice: validation, ProblemDetail codes, JWT-only player id.
- Integration (Testcontainers Postgres + Kafka): full saga against a fake wallet answering on
  `wallet.wallet.events.v1`; home-view projection of `RouteOpened` / `RouteClosed`.
- Smoke: register, open DXB → LHR, Home shows the arc and cash reduced; open with too little cash
  → route `CANCELLED`, balance unchanged.

## Out of scope for 5b

Aircraft assignment, schedules, demand and ticket revenue, hubs/Airline aggregate, refunds on
close, `PlayerRankChanged`.
