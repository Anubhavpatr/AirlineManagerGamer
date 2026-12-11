# Brief: fleet-service (phase 6a)

> Status: **implemented, see [ADR 0011](../adr/0011-fleet-context.md)** (with
> [ADR 0012](../adr/0012-runway-category-and-home-fleet.md) for World and Home and
> [ADR 0013](../adr/0013-frontend-fleet.md) for the frontend). This was the starting point for the
> agents that built phase 6a. Read `ARCHITECTURE.md` (sections 3, 5, 6, 7, 12 and 13), ADR 0005 (world), ADR 0006
> (wallet credit/debit) and ADR 0008 (network) first. Write ADR 0011 (fleet context) as the first
> commit and record there any decision that differs from this brief.

## Where the game mechanics come from

We looked at how established airline-management games handle aircraft, to pick mechanics that
players will recognise. These are notes in our own words. The names, numbers, wording and look of
our game stay our own: copy no text, artwork, aircraft lists or prices from these sources.

| Source | Fetched? | What we took from it |
|---|---|---|
| LevelWinner beginner's guide to Playrion's *Airlines Manager* | yes | A route needs an aircraft whose range covers it. Aircraft and airports have a category from 1 to 10 that comes from runway length. Seats are split into Economy, Business and First, with a cap for each class. Flights go into a weekly calendar. Putting too many aircraft on one route leaves seats empty and loses money. Aircraft wear out and age. A light check clears wear, and a heavy check also makes the aircraft younger at a higher price. Repair cost grows with aircraft size. The guide gives very few numbers. |
| help.airlines-manager.com, category "Managing my airline network" | yes (category page and 6 articles: purchase/lease, managing aircraft, open a route, schedule flights, hubs, network overview) | Aircraft can be bought new (you can change the seats) or leased (cheaper at first, paid weekly, fixed seats). Aircraft have a short-, medium- or long-haul class, and cargo aircraft are a separate kind. A route fits an aircraft when the route's category is at least the aircraft's. Range limits the one-way distance. Round-trip time is roughly twice the flight time plus about an hour on the ground at each end. Premium seats take more cabin space than Economy seats. Players fill a week of flying, aim for high use and avoid offering more seats than demand. The minimum route distance is 100 km. |
| help.airlines-manager.com, "Maintenance" article (linked from the network category) | yes | Wear is a percentage that grows faster as the aircraft ages. Above a high threshold the aircraft cannot take off, and near 100 % it is grounded. A light check sets wear to 0. A heavy check sets wear to 0 and also resets age. Maintenance spending counts as a running cost. |
| help.airlines-manager.com, category "Improving my airline's characteristics" | category page only | It lists research and service articles (R&D, cabin services). None of them are needed for 6a, so we did not read them. |
| help.airlines-manager.com, category "Managing my finances" | yes (category page and 4 articles: accounting, cash flow, bank loans, market loans) | Daily "structural profit" equals revenue minus wages, maintenance, weekly rent and loan payments spread over 7 days. Loans are repaid weekly. These belong to later Finance and Revenue phases, not to fleet. |

Pages listed in those categories that we did not fetch (out of scope for 6a): R&D, services,
typical week, internal audit or pricing, crisis management, cash-flow forecast, alliances.
Nothing failed to load.

**Our design choices, based on those notes:**

- Buying (no leasing in 6a), range, runway category, three seat classes with cabin-space units,
  a weekly flying budget per aircraft, wear and age with Check A and Check D.
- **Deferred:** demand, ticket prices, revenue and the oversupply penalty (a later Operations or
  Revenue context), leasing, cargo, used-aircraft market, R&D discounts, loans.

## Bounded contexts and ownership

| Concept | Owner | Why |
|---|---|---|
| **Aircraft model** (type, maker, range, speed, category, cabin size, price, check costs) | **Fleet**, read-only reference data seeded by migration, like World's airports | Only Fleet uses it, and a catalogue of aircraft is a fleet concept. If shops or research need it later, they read `GET /api/fleet/models`. |
| **Aircraft** (one plane owned by a player: model, seats, wear, age, assignment) | **Fleet**, aggregate `Aircraft` | Core aggregate of the new context. |
| **Runway category** of an airport | **World** (derived from `runwayMeters`) | The airport is World's reference data. The category is a pure function of a value World already owns. |
| Route (airports, distance) | **Network** | Fleet keeps a local copy built from network events and never reads network tables. |
| Money | **Wallet** | Only through `wallet.DebitRequested` / `CreditRequested` (ADR 0006). |

New ubiquitous language (add to section 3): **Aircraft model**, **Aircraft**, **Fleet** (all
aircraft of one player), **Cabin layout** (seats per class), **Runway category**,
**Weekly rotations**, **Wear**, **Check A**, **Check D**.

## World change: runway → category

Our `Airport` only has `runwayMeters`. World adds a value object `RunwayCategory` (1..10) in
`world.domain.model`, computed from runway length. No migration is needed because it is derived,
not stored:

| Category | Longest runway at least |
|---|---|
| 1 | 0 m |
| 2 | 1,000 m |
| 3 | 1,300 m |
| 4 | 1,600 m |
| 5 | 1,900 m |
| 6 | 2,200 m |
| 7 | 2,500 m |
| 8 | 2,800 m |
| 9 | 3,100 m |
| 10 | 3,400 m |

The thresholds are ours, in steps of 300 m. ADR 0011 may tune them but must keep them monotonic.

- `Airport.runwayCategory()` with a domain unit test at each boundary.
- `AirportResponse` gains `runwayCategory` (int). This is an **additive** change to World's HTTP
  contract: consumers ignore unknown fields. Add it to ADR 0005 as an amendment line.
- **Fit rule** (Fleet's domain): an aircraft can serve a route when
  `model.category <= min(origin.runwayCategory, destination.runwayCategory)` **and**
  `model.rangeKm >= route.distanceKm`.

## Service

| Item | Value |
|---|---|
| Service | `services/fleet-service`, package `com.airlinemanager.fleet` |
| Port | 8087 |
| Schema | `fleet` (`currentSchema=fleet`) |
| Gateway | `/api/fleet/**` → fleet-service |
| Topic it owns | `fleet.aircraft.events.v1` (3 partitions in dev), key `playerId` |
| Consumes | `wallet.wallet.events.v1` (group `fleet-service`), `network.route.events.v1` (group `fleet-service`) |
| Sends | `wallet.DebitRequested` v1 to `wallet.wallet.commands.v1`, through its own outbox |
| Calls (sync, ACL) | world-service `GET /api/world/airports/{iata}` for `runwayCategory` (cached) |

Checklist from section 12 applies (settings, compose, gateway, CI image list, `outbox_event` and
`processed_event` in `V1`, `ArchitectureTest`).

## Domain model

**Reference data `AircraftModel`** (`AircraftModelId`, a short code such as `"AM-220"`), seeded in
`V2`. It is an entity, not an `AggregateRoot` (the same choice as World's `Airport`). Fields:
`name`, `maker`, `rangeKm`, `cruiseKmh`, `category` (1..10), `cabinUnits` (Economy-equivalent
space), `maxBusiness`, `maxFirst`, `price` (CASH), `checkACost`, `checkDCost`. Seed about 12
fictional models across short-, medium- and long-haul, with our own names and numbers. Do not use
real manufacturers' model names.

**Aggregate `Aircraft`** (`AircraftId`, UUID):

| Field | Type | Notes |
|---|---|---|
| `id`, `playerId` | | owner from JWT |
| `modelId` | `AircraftModelId` | plus a snapshot of range, speed, category and cabin size taken at purchase (models can be re-seeded) |
| `registration` | `String` | generated, e.g. `AM-7Q3K`. Unique per player. |
| `cabin` | `CabinLayout(economy, business, first)` | value object |
| `status` | `PENDING_PAYMENT` → `IN_SERVICE` or `CANCELLED`; `IN_SERVICE` → `SOLD` (6b) | |
| `assignment` | `Assignment(routeId, weeklyRotations)` or empty | one route at a time |
| `wear` | `WearState(flownHoursSinceCheck, ageMonthsSinceCheckD, lastCheckAt)` | see below |
| `debitRequestId` | `RequestId` | |
| `orderedAt`, `deliveredAt` | `Instant` | |

Invariants (each with a domain unit test):

- **Cabin:** `economy + 2·business + 3·first <= cabinUnits`, `business <= maxBusiness`,
  `first <= maxFirst`, all counts `>= 0` and the total `> 0`. Premium seats cost cabin space. That
  is why the trade-off exists. The 1:2:3 weights are ours and are recorded in the ADR.
- **Fit:** `assignTo(route)` requires the fit rule above, `status == IN_SERVICE`, the route owned
  by the same player and `ACTIVE` in Fleet's replica, and wear below the take-off limit.
- **Weekly budget:** round trip in hours = `2 × (distanceKm / cruiseKmh + 1)`. An aircraft has
  **168 game hours** a week, so `weeklyRotations × roundTrip <= 168` and `weeklyRotations >= 1`.
  6a stores a rotation count. A slot-by-slot weekly calendar UI is 6b (`ScheduledFlight` entity
  inside `Aircraft`, no overlaps).
- **Wear:** wear % = `flownHours × rate(ageBand)`, capped at 100. `ageBand` runs 1..5 and goes up
  one band per 30 game days since the last Check D. Use our own rates per band. At 80 % or more
  the aircraft cannot be assigned or keep its assignment (`fleet.aircraft_worn_out`). At 100 % it
  is grounded. Flown hours are **derived** from game time and the rotation count since the last
  assignment change or check (`rotations × roundTrip × weeks elapsed`). No ticking job, the same
  idea as the game clock in home-view. The game clock comes from `world.GameWorldStarted`, which
  Fleet also consumes, or from a `GameClock` port.
- **Checks:** `startCheckA()` resets wear. `startCheckD()` resets wear and the age band. Each
  costs cash through the same debit saga. While a check is pending, the aircraft keeps flying.
  Checks are allowed only when wear is above 10 %, which stops players spamming checks.
- `confirmPayment` / `rejectPayment` are guarded by request id and idempotent, exactly as in
  `Route`.

Domain events: `AircraftOrdered`, `AircraftDelivered`, `AircraftOrderCancelled`,
`CabinConfigured`, `AircraftAssigned`, `AircraftUnassigned` (reason `player`, `route_closed` or
`worn_out`), `MaintenanceCheckRequested`, `MaintenanceCheckCompleted`,
`MaintenanceCheckRejected`.

**Local replica `OwnedRoute`** (not an aggregate; table `route_replica`): built from
`network.RouteOpened` (insert with distance and both IATA codes) and `network.RouteClosed` (mark
closed). On `RouteClosed`, the use case `UnassignAircraftFromClosedRoute` loads every aircraft
assigned to that route, one transaction per aircraft (one aggregate per transaction), and emits
`AircraftUnassigned(route_closed)`. Fleet resolves runway categories through the world ACL when a
route is first stored, and keeps them on the replica row.

## The saga (buying an aircraft)

```
Player ── POST /api/fleet/aircraft {modelId, cabin} ──► fleet-service
   1. load AircraftModel (404 fleet.model_not_found); validate cabin against the model
   2. Aircraft.order(...)  status PENDING_PAYMENT
      outbox: fleet.AircraftOrdered      (fleet.aircraft.events.v1)
      outbox: wallet.DebitRequested      (wallet.wallet.commands.v1, CASH, model.price,
                                          reason "aircraft.purchase", requestId = debitRequestId)
   ◄── 202 { aircraftId, status: PENDING_PAYMENT, price }

wallet ── WalletDebited / WalletDebitRejected (requestId) ──► fleet-service
   3a. Debited  → deliver() → IN_SERVICE → outbox fleet.AircraftDelivered
   3b. Rejected → reject()  → CANCELLED  → outbox fleet.AircraftOrderCancelled (reason = rejectionCode)
```

- The same rules apply as for network (ADR 0008): ignore other event types and unknown
  `requestId`s, look up by unique `debit_request_id` with `PESSIMISTIC_WRITE`, use the inbox by
  `eventId`, and run a payment timeout job (default 10 min, `fleet.payment_timeout`). For a late
  debit after a timeout, compensate with `wallet.CreditRequested` and reason `aircraft.refund`.
- Checks A and D use the same pattern with reasons `aircraft.check_a` and `aircraft.check_d`. To
  keep request ids per purpose, store the pending check's `requestId` on the aircraft. Only one
  pending money request per aircraft is allowed at a time (`fleet.payment_pending`).
- Delivery is instant in 6a. A game-time delivery delay is 6b.
- Selling (6b): `CreditRequested` for a share of the price that falls with age band and wear.

## Integration events (add to ARCHITECTURE.md section 7)

All are on `fleet.aircraft.events.v1`, key `playerId`, `eventVersion` 1. Payload records go in
`adapter.out.messaging`.

| Event | Payload |
|---|---|
| `fleet.AircraftOrdered` | `aircraftId`, `playerId`, `modelId`, `price`, `requestId` |
| `fleet.AircraftDelivered` | `aircraftId`, `playerId`, `modelId`, `modelName`, `registration`, `economy`, `business`, `first` |
| `fleet.AircraftOrderCancelled` | `aircraftId`, `playerId`, `reason` |
| `fleet.AircraftAssigned` | `aircraftId`, `playerId`, `routeId`, `weeklyRotations` |
| `fleet.AircraftUnassigned` | `aircraftId`, `playerId`, `routeId`, `reason` |
| `fleet.MaintenanceCheckCompleted` | `aircraftId`, `playerId`, `check` (`A` or `D`) |

`CabinConfigured` and the check request and reject events stay internal in 6a. They are domain
events that are not published, which is allowed when no other context needs them. Add the
consumer rows: `fleet-service` on `wallet.wallet.events.v1` and `network.route.events.v1`.

## Projection into home-view

The Home screen has a **Fleet** button (section 1). Project only what that button shows:

- `home_fleet(player_id PK, aircraft_count, unassigned_count, event_at)` from
  `AircraftDelivered` (+1 aircraft, +1 unassigned), `AircraftAssigned` (-1 unassigned) and
  `AircraftUnassigned` (+1 unassigned). Changes are applied once per `eventId` (inbox) because
  these are counters. Events for a player arrive in order thanks to the `playerId` key.
- Wear is derived from game time, so home-view does not show "needs check" in 6a.
- **Contract:** add `"fleet": { "aircraft": 3, "unassigned": 1 }` to `GET /api/home/me`, `null`
  until the first fleet event. Section 6 says the shape never changes. This is an **additive**
  v1 field and the frontend ignores unknown fields. Record the amendment in ADR 0011 and in
  section 6.
- Optional for the globe: an aircraft count per route (`routes[].aircraft`, additive). Decide
  this in 6a only if it is cheap. Otherwise leave it for 6b.

## HTTP API (fleet-service)

| Method | Path | Result |
|---|---|---|
| `GET` | `/api/fleet/models?routeId=` | catalogue. With `routeId`, each model also has `fits` (bool) and `maxWeeklyRotations` for that route. |
| `POST` | `/api/fleet/aircraft` `{ modelId, economy, business, first }` | `202 { aircraftId, status, price }` |
| `GET` | `/api/fleet/aircraft` | the player's fleet with status, wear %, age band, assignment |
| `GET` | `/api/fleet/aircraft/{id}` | own aircraft only, otherwise `404` |
| `PUT` | `/api/fleet/aircraft/{id}/cabin` | reconfigure. Allowed only while unassigned. |
| `PUT` | `/api/fleet/aircraft/{id}/assignment` `{ routeId, weeklyRotations }` | assign or reassign |
| `DELETE` | `/api/fleet/aircraft/{id}/assignment` | unassign |
| `POST` | `/api/fleet/aircraft/{id}/checks` `{ "type": "A" }` | `202`, paid through the saga |

Error codes: `fleet.model_not_found`, `fleet.invalid_cabin`, `fleet.out_of_range`,
`fleet.runway_too_short`, `fleet.weekly_hours_exceeded`, `fleet.route_not_active`,
`fleet.aircraft_not_in_service`, `fleet.aircraft_worn_out`, `fleet.payment_pending`,
`fleet.check_not_needed`.

## Tests expected

- **Domain:** cabin rule, fit rule (range and runway, each boundary), round-trip and weekly
  budget, wear by age band, check transitions, saga guards.
- **World:** `RunwayCategory` at every threshold. `AirportResponse` web slice shows the field.
- **Application with fakes:** order → command and event, debited, rejected, timeout, late debit
  refund, route closed → aircraft unassigned.
- **Integration (Testcontainers):** purchase saga against a fake wallet, route replica from
  network events, home-view `home_fleet` projection.
- **Smoke:** buy a short-haul model, assign it to DXB → LHR (expect `fleet.out_of_range` if the
  range is too short), close the route and see the aircraft become unassigned.

## Building it with three agents in parallel

Freeze the event payloads above and the two HTTP additions (`runwayCategory`, Home `fleet`) in
all three prompts before anyone starts. Each agent then works only on its own files:

| Agent | Branch | Owns | Depends on |
|---|---|---|---|
| **1: fleet-service** | `feat/fleet-service` | the whole new service: ADR 0011, domain, saga, route replica, world ACL (written against the frozen `runwayCategory` field, with a stub in tests), gateway, compose, CI | frozen contracts only |
| **2: world + home-view** | `feat/fleet-world-home` | `RunwayCategory` in world-service, ADR 0005 amendment, home-view `home_fleet` migration, listener, Home `fleet` field, its Testcontainers test | frozen contracts only |
| **3: frontend** | `feat/fleet-ui` | `features/fleet` slice: catalogue with fit filter for a chosen route, buy form with a cabin slider that enforces the 1:2:3 space rule on the client, fleet list with wear bar and check buttons, assign dialog, Home Fleet button count | frozen HTTP contract; mock API in Vitest |

The expected merge conflicts are the same as in 5b: `ARCHITECTURE.md` (keep every agent's rows),
`docker-compose.yml` and the gateway routes. The integrator merges 1 → 2 → 3 and runs the contract
check, the build, the integration tests and a smoke test.

## Out of scope for 6a

Leasing, the used-aircraft market, selling (6b), slot-by-slot weekly calendar (6b), delivery
delay, cargo, demand, ticket pricing and revenue (the oversupply penalty lives there), hubs and
the Airline aggregate, R&D discounts, staff, loans.
