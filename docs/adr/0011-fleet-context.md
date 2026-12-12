# ADR 0011: Fleet context (fleet-service): aircraft, purchase and check sagas

- Status: accepted
- Date: 2026-12-11
- Implements: [brief](../next/fleet-service-brief.md) (phase 6a), using [ADR 0005](0005-world-context.md)
  (game clock, airports), [ADR 0006](0006-wallet-credit-debit.md) (wallet requests) and
  [ADR 0008](0008-network-context.md) (the saga pattern, route events)

## Purpose

The Fleet context (Core) owns the **aircraft** a player buys and flies on their routes, and the
read-only catalogue of **aircraft models**. Buying an aircraft and paying for its maintenance
checks cost cash, paid through the same choreographed saga with the Wallet context as opening a
route.

## Ubiquitous language

- **Aircraft model**: reference data (`AircraftModelId`, a short code such as `KS-40`): name, maker,
  range, cruise speed, runway category, cabin size, seat caps, price, check costs. Fictional.
- **Aircraft**: one plane owned by a player (`AircraftId`, UUID). Aggregate root.
- **Fleet**: all aircraft of one player.
- **Cabin layout**: seats per class (`economy`, `business`, `first`).
- **Cabin units**: the cabin's space in Economy-seat equivalents. Economy takes 1 unit, Business 2,
  First 3 (our weights).
- **Runway category**: 1..10, derived by World from an airport's longest runway. A model needs at
  least its own category at both ends of a route.
- **Weekly rotations**: round trips per game week an aircraft flies on its route.
- **Wear**: 0..100 %, grows with flown hours, faster as the aircraft ages.
- **Age band**: 1..5, one band per 30 game days since delivery or the last Check D.
- **Check A**: light check, wear back to 0. **Check D**: heavy check, wear to 0 and age band to 1.
- **Money request**: a debit (purchase, check) or credit (refund) fleet-service asks of the wallet,
  identified by its `requestId`.

## Reference data `AircraftModel`

An entity, not an aggregate root (same choice as World's `Airport`). Table `aircraft_model`,
created and seeded by Flyway `V2`; read-only, no events, no write API. Twelve fictional models from
four fictional makers (Kestrel Aerospace, Aerolis, Meridian Aeroworks, Norrsky Aviation), our own
names and numbers:

| Id | Name | Maker | Range km | Cruise km/h | Cat | Cabin units | Max J | Max F | Price | Check A | Check D |
|---|---|---|---|---|---|---|---|---|---|---|---|
| KS-40 | Kestrel 40 | Kestrel Aerospace | 1,600 | 520 | 3 | 48 | 8 | 0 | 1,200,000 | 18,000 | 120,000 |
| KS-70 | Kestrel 70 | Kestrel Aerospace | 2,200 | 560 | 4 | 76 | 12 | 0 | 1,450,000 | 22,000 | 145,000 |
| AL-100 | Aerolis Swift 100 | Aerolis | 3,000 | 780 | 5 | 104 | 16 | 0 | 2,400,000 | 36,000 | 240,000 |
| AL-140 | Aerolis Swift 140 | Aerolis | 3,600 | 820 | 6 | 140 | 24 | 8 | 3,600,000 | 54,000 | 360,000 |
| MR-170 | Meridian M170 | Meridian Aeroworks | 5,600 | 830 | 6 | 180 | 30 | 12 | 4,800,000 | 72,000 | 480,000 |
| MR-200 | Meridian M200 | Meridian Aeroworks | 6,400 | 840 | 7 | 210 | 36 | 12 | 5,900,000 | 88,000 | 590,000 |
| NS-230 | Norrsky Fjord 230 | Norrsky Aviation | 7,400 | 850 | 7 | 240 | 40 | 16 | 7,200,000 | 108,000 | 720,000 |
| NS-260 | Norrsky Fjord 260 | Norrsky Aviation | 9,800 | 860 | 8 | 280 | 48 | 20 | 9,500,000 | 142,000 | 950,000 |
| MR-300 | Meridian M300 | Meridian Aeroworks | 11,500 | 880 | 8 | 330 | 60 | 24 | 13,000,000 | 195,000 | 1,300,000 |
| AL-330 | Aerolis Horizon 330 | Aerolis | 13,500 | 900 | 9 | 380 | 70 | 28 | 16,500,000 | 247,000 | 1,650,000 |
| NS-400 | Norrsky Aurora 400 | Norrsky Aviation | 14,800 | 900 | 9 | 440 | 80 | 32 | 21,000,000 | 315,000 | 2,100,000 |
| MR-500 | Meridian M500 | Meridian Aeroworks | 15,500 | 910 | 10 | 560 | 100 | 40 | 29,000,000 | 435,000 | 2,900,000 |

**Seed prices:** the cheapest model (KS-40, 1,200,000) is at most 1,500,000 CASH and fits a short
route between two large airports (e.g. LHR–CDG, about 350 km, both category ≥ 8). A new player
starts with 5,000,000 (ADR 0003), opens such a route for about 85,000 (ADR 0008) and can still buy
it. Check A costs about 1.5 % of the price, Check D about 10 %.

## Aggregate `Aircraft`

Fields as in the brief, plus a **snapshot** of the model taken at purchase (name, range, cruise
speed, category, cabin units, max Business, max First: models can be re-seeded) and the list of
**money requests** (below). `registration` is generated, `AM-` plus four characters from `A-Z0-9`
(e.g. `AM-7Q3K`), unique per player: a transaction-scoped advisory lock on the player
(`fleet.registration:<playerId>`) is taken before the uniqueness check, with a unique index
`(player_id, registration)` as the backstop (ADR 0001).

```
PENDING_PAYMENT ──purchase paid──────────► IN_SERVICE   (SOLD in 6b)
       ├──purchase rejected──────────────► CANCELLED    (reason = wallet rejection code)
       └──payment timeout────────────────► CANCELLED    (reason = fleet.payment_timeout)
```

### Invariants (each has a domain unit test)

- **Cabin:** `economy + 2·business + 3·first <= cabinUnits`, `business <= maxBusiness`,
  `first <= maxFirst`, all counts `>= 0`, total seats `> 0` (`fleet.invalid_cabin`). The 1:2:3
  weights are ours. The cabin can be changed only while the aircraft is `IN_SERVICE` and
  unassigned (`fleet.aircraft_not_in_service`, `fleet.aircraft_assigned`).
- **Fit** (`assignTo`): `status == IN_SERVICE`; the route is the same player's and `ACTIVE` in
  Fleet's replica (`fleet.route_not_active`); `model.rangeKm >= route.distanceKm`
  (`fleet.out_of_range`); `model.category <= min(origin.runwayCategory, destination.runwayCategory)`
  (`fleet.runway_too_short`); wear below the take-off limit (`fleet.aircraft_worn_out`).
- **Weekly budget:** round trip in hours = `2 × (distanceKm / cruiseKmh + 1)`. We count in whole
  game minutes, rounding each flight leg **up**: `roundTripMinutes = 2 × (ceil(60 · distanceKm /
  cruiseKmh) + 60)`. A week has 168 game hours (10,080 minutes): `1 <= weeklyRotations` and
  `weeklyRotations × roundTripMinutes <= 10,080` (`fleet.weekly_hours_exceeded`).
  `maxWeeklyRotations = floor(10,080 / roundTripMinutes)`.
- **At most one pending money request per aircraft** (`fleet.payment_pending`): a check cannot be
  requested while the purchase or another check waits for the wallet. Guarded by the aggregate
  under `PESSIMISTIC_WRITE`, backstopped by a partial unique index on pending requests.
- `confirmPayment` / `rejectPayment` are guarded by request id and idempotent, as in `Route`.

### Wear and age (derived, no ticking job)

Game time comes from `world.GameWorldStarted`, which Fleet consumes and caches in a one-row
`game_clock` table like home-view does (ADR 0005); **no synchronous call to world for the clock**.
The aircraft stores **real instants** (delivery, last check, last assignment change) and converts
real durations into game durations with the cached clock: the game time between two real instants
`a` and `b` is `(max(b, startedAt) − max(a, startedAt)) × speed`, which is exactly the difference of
ADR 0005's formula (before the start the clock stands still). A started world never changes its
speed (ADR 0005), so this equals the difference of the two game times. Until the clock is known,
no game time passes: wear 0, age band 1.

- **Flown hours since the last check** = minutes banked at the last assignment change +
  `weeklyRotations × roundTripMinutes × gameMinutesSinceThatChange / 10,080` while assigned.
- **Age band** = `min(5, 1 + floor(gameDaysSinceDeliveryOrCheckD / 30))`.
- **Wear %** = `min(100, floor(flownHours × rate(ageBand)))`. The rate of the **current** band
  applies to all hours flown since the last check (simple, and it makes old aircraft visibly
  worse). Our rates, in % per flown hour:

  | Age band | 1 | 2 | 3 | 4 | 5 |
  |---|---|---|---|---|---|
  | Rate | 0.10 | 0.12 | 0.15 | 0.20 | 0.25 |

  A new aircraft flying 150 hours a week reaches the take-off limit after about 5 game weeks.
- **Take-off limit 80 %:** at 80 % or more an aircraft cannot be assigned (`fleet.aircraft_worn_out`)
  and loses its assignment: the **worn-out job** (`app.fleet.worn-out-check-interval`, default
  1 minute) lists assigned aircraft without locks and, for each, under `PESSIMISTIC_WRITE` in its
  own transaction, unassigns those at or above the limit with `AircraftUnassigned(worn_out)`. Between
  runs an aircraft can fly a little past 80 % (at speed 60, one game hour). **100 %** is the cap
  ("grounded"); in 6a it behaves like ≥ 80 %.
- **Checks:** allowed only when wear is **above 10 %** (`fleet.check_not_needed`) and the aircraft
  is `IN_SERVICE`. The aircraft keeps flying while the check is pending. On payment, Check A sets
  flown hours to 0; Check D also restarts the age (band 1). Both re-anchor the assignment segment at
  that instant.

### Money requests (the saga state)

Each debit fleet-service sends is a `MoneyRequest` child entity of the aircraft (table
`aircraft_money_request`): `requestId`, purpose (`PURCHASE`, `CHECK_A`, `CHECK_D`), amount,
state (`PENDING` → `PAID` | `REJECTED` | `EXPIRED`), requested and resolved instants and an optional
`refundRequestId`. Keeping every request (not only the current one) lets a late answer to an old
check still find its aircraft and be refunded once.

| Answer / event | Request `PENDING` | Request `EXPIRED` | otherwise |
|---|---|---|---|
| `WalletDebited` | `PAID`; purchase → `IN_SERVICE` + `AircraftDelivered`; check → wear reset + `MaintenanceCheckCompleted` | first time: refund (`AircraftRefundRequested` → `wallet.CreditRequested`, new request id, reason `aircraft.refund`), WARN log; afterwards no-op | no-op |
| `WalletDebitRejected` | `REJECTED`; purchase → `CANCELLED` (reason = rejection code) + `AircraftOrderCancelled`; check → `MaintenanceCheckRejected` (internal) | no-op | no-op |
| timeout (`app.fleet.payment-timeout`, 10 min) | `EXPIRED`; purchase → `CANCELLED` (`fleet.payment_timeout`); check → `MaintenanceCheckRejected` (internal) | – | – |

### Domain events

| Domain event | Integration message |
|---|---|
| `AircraftOrdered` | `fleet.AircraftOrdered` on `fleet.aircraft.events.v1` |
| `AircraftPaymentRequested` | `wallet.DebitRequested` (reason `aircraft.purchase`) |
| `AircraftDelivered` | `fleet.AircraftDelivered` |
| `AircraftOrderCancelled` | `fleet.AircraftOrderCancelled` |
| `CabinConfigured` | internal |
| `AircraftAssigned` | `fleet.AircraftAssigned` |
| `AircraftUnassigned` | `fleet.AircraftUnassigned` (reason `player`, `route_closed`, `worn_out`) |
| `MaintenanceCheckRequested` | `wallet.DebitRequested` (reason `aircraft.check_a` / `aircraft.check_d`) |
| `MaintenanceCheckCompleted` | `fleet.MaintenanceCheckCompleted` |
| `MaintenanceCheckRejected` | internal |
| `AircraftRefundRequested` | `wallet.CreditRequested` (reason `aircraft.refund`) |

**Reassigning** to another route (or the same route with another rotation count) records
`AircraftUnassigned(player)` for the old route, then `AircraftAssigned` for the new one, so
projections that count unassigned aircraft stay right. The two events get instants 1 µs apart (`AircraftUnassigned` first),
because the outbox relay orders by `(occurredAt, eventId)` and event ids are random: with equal
instants the order on the topic was a coin flip (found at integration). Assigning the same route with the same
rotation count changes nothing and records nothing.

## Route replica

Fleet never reads network's tables. Table `route_replica` (not an aggregate): built from
`network.RouteOpened` (insert `ACTIVE` with both IATA codes and the distance) and
`network.RouteClosed` (mark `CLOSED`; a tombstone row if the route is unknown, so a late
`RouteOpened` of a closed route is ignored). Other route events are ignored.

On `RouteClosed` the listener first records the closure (inbox + replica row, one transaction,
under `PESSIMISTIC_WRITE` on the replica row), then `UnassignAircraftFromClosedRoute` loads every
aircraft still assigned to that route and unassigns each in **its own transaction** (one aggregate
per transaction) with `AircraftUnassigned(route_closed)`. The second step runs on every delivery,
even a duplicate one, so a crash between the two steps is repaired by the redelivery. Assigning
holds a share lock on the replica row, so an assignment and a closure of the same route cannot
interleave: either the closure waits and then sees the new assignment, or the assignment sees
`CLOSED`.

## Runway categories from world-service (anti-corruption layer)

Output port `RunwayCategories.categoryOf(iata)`; adapter `adapter.out.world` calls
`GET /api/world/airports/{iata}` and reads the additive field `runwayCategory` (int 1..10, frozen
contract; Agent 2 adds it to world-service). As in ADR 0008: the caller's JWT is forwarded, found
categories are cached for the process lifetime, world `404` → empty, anything else (down, 5xx,
missing or invalid `runwayCategory`) → `503 fleet.airports_unavailable`.

**Difference from the brief:** the brief resolves categories "when a route is first stored", but
that happens in a Kafka listener, where there is no caller token to forward and world requires one
(ADR 0008 consequence). Fleet therefore resolves them **lazily, inside the player's request** that
needs them (`GET /api/fleet/models?routeId=`, `PUT …/assignment`), outside any transaction, and then
stores them on the replica row so later requests need no call.

## The sagas

Purchase, as the brief: `POST /api/fleet/aircraft` → model lookup (`404 fleet.model_not_found`),
cabin check, `Aircraft.order(...)` (`PENDING_PAYMENT`), outbox `fleet.AircraftOrdered` +
`wallet.DebitRequested` (CASH, `model.price`, reason `aircraft.purchase`, `requestId` = the purchase
request) → `202 {aircraftId, status, price}`. Checks: `POST /api/fleet/aircraft/{id}/checks` →
outbox `wallet.DebitRequested` (reason `aircraft.check_a` / `aircraft.check_d`, cost from the
current model) → `202 {aircraftId, check, cost}`.

The wallet listener (group `fleet-service`, DLT `wallet.wallet.events.v1.fleet-service.dlt`)
handles `WalletDebited` and `WalletDebitRejected` only; other types, unknown request ids and
another player's request ids are ignored. The aircraft is found by request id and loaded with
`PESSIMISTIC_WRITE`. Idempotency: inbox by `eventId` plus the request states above. Delivery is
instant in 6a.

The **payment timeout job** (`app.fleet.payment-timeout`, default 10 minutes, checked every
`app.fleet.payment-timeout-check-interval`, default 30 s) lists aircraft with an overdue pending
request without locks, then expires each in its own transaction under the row lock after checking
again. Safe on several replicas.

## HTTP API

As the frozen contract: `GET /api/fleet/models?routeId=`, `POST /api/fleet/aircraft`,
`GET /api/fleet/aircraft`, `GET /api/fleet/aircraft/{id}`, `PUT /api/fleet/aircraft/{id}/cabin`,
`PUT /api/fleet/aircraft/{id}/assignment`, `DELETE /api/fleet/aircraft/{id}/assignment` (`204`, also
when nothing is assigned), `POST /api/fleet/aircraft/{id}/checks`. `playerId` only from the JWT
`sub`; another player's aircraft (or a malformed id) is `404 fleet.aircraft_not_found`. The list is
newest first, every status.

## Events (ARCHITECTURE.md section 7)

All on `fleet.aircraft.events.v1` (3 partitions in dev), key `playerId`, `eventVersion` 1,
envelope `aggregateType` `Aircraft`, payload records in `adapter.out.messaging`:

| Event | Payload |
|---|---|
| `fleet.AircraftOrdered` | `aircraftId`, `playerId`, `modelId`, `price`, `requestId` |
| `fleet.AircraftDelivered` | `aircraftId`, `playerId`, `modelId`, `modelName`, `registration`, `economy`, `business`, `first` |
| `fleet.AircraftOrderCancelled` | `aircraftId`, `playerId`, `reason` |
| `fleet.AircraftAssigned` | `aircraftId`, `playerId`, `routeId`, `weeklyRotations` |
| `fleet.AircraftUnassigned` | `aircraftId`, `playerId`, `routeId`, `reason` (`player`, `route_closed`, `worn_out`) |
| `fleet.MaintenanceCheckCompleted` | `aircraftId`, `playerId`, `check` (`A` or `D`) |

Sends `wallet.DebitRequested` v1 and `wallet.CreditRequested` v1 to `wallet.wallet.commands.v1`
(envelope `aggregateType` `Wallet`, `aggregateId` = `playerId`). Consumes `wallet.wallet.events.v1`,
`network.route.events.v1` and `world.world.events.v1`, group `fleet-service`, DLT
`<topic>.fleet-service.dlt` each.

## Storage

Own schema `fleet` (`spring.flyway.schemas=fleet`, JDBC `currentSchema=fleet`), port 8087. `V1`:
`aircraft`, `aircraft_money_request`, `route_replica`, `game_clock`, `outbox_event`,
`processed_event`. `V2`: `aircraft_model` and its seed.

## Differences from the brief

1. Runway categories are resolved lazily inside the player's request, not when the replica row is
   first stored (no token in a Kafka listener; see above).
2. Payments are a list of `MoneyRequest` child entities instead of `debitRequestId` plus the
   pending check's request id, so a late debit for an old, timed-out check is refunded too.
3. Fleet also consumes `world.world.events.v1` (game clock) and also sends `wallet.CreditRequested`
   (`aircraft.refund`); the brief's service table lists only wallet and network, and only debits.
4. Additional error codes (additive): `fleet.aircraft_assigned` (409, cabin change while
   assigned), `fleet.airports_unavailable` (503), `request.invalid` (400, as the other services).
   `GET /api/fleet/models?routeId=` with a route that is not the player's active route answers
   `409 fleet.route_not_active`.
5. Wear and age are computed from stored real instants and the cached clock speed (equivalent to
   game time while the speed never changes, which ADR 0005 guarantees). Wear uses the current age
   band's rate for all hours since the last check.
6. Losing the assignment at 80 % is done by a periodic job (no job ticks wear; it only enforces the
   limit). Grounding at 100 % behaves like the 80 % limit in 6a.
7. A pending check that gets no answer expires with `fleet.payment_timeout` (internal
   `MaintenanceCheckRejected`); the brief only described the purchase timeout.
8. The model snapshot also keeps name, max Business and max First (needed for the cabin rule and
   the API after a re-seed).
9. `ArchitectureTest` allows Spring HTTP client types in `adapter.out.world` (as network-service).

## Consequences

- The fleet is fully usable while world-service is down, except for the first fit check of a route
  whose airports' categories are not yet cached or stored.
- The runway-category cache never expires; a category change in World needs a restart, and replica
  rows keep the value they stored (same trade-off as network's airport snapshot).
- Wear is only as fresh as the clock cached from `GameWorldStarted`. A world restarted with another
  speed (a new `GameWorldStarted`) rescales the derived wear of every aircraft. Changing the speed
  of a running world is a future use case (ADR 0005) and will need a re-anchoring here too.
- `aircraft_money_request` grows by one row per purchase and check; fine for 6a.
- Out of scope for 6a: leasing, selling (6b), slot-by-slot calendar (6b), delivery delay, cargo,
  demand, revenue, hubs, R&D discounts.

## Amendment (round 7, [ADR 0023](0023-operations-upstream-and-home.md))

- `fleet.AircraftAssigned` v1 gains `economy`, `business`, `first`, `cruiseKmh`, `roundTripMinutes`
  and `distanceKm` (additive), so Operations can fly an assignment without calling Fleet. The cabin
  cannot change while assigned, and a schedule change still re-publishes `AircraftUnassigned` then
  `AircraftAssigned` (ADR 0021), so the last `AircraftAssigned` always describes the current week.
  No migration.
