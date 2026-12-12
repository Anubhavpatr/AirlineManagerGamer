# Brief: operations and revenue (phase 7)

> Status: **brief, not implemented.** This is the starting point for the agents that build phase
> 7. Read `ARCHITECTURE.md` (sections 3, 5, 6, 7, 12 and 13), ADR 0005 (world: game clock,
> airports), ADR 0006 (wallet credit/debit), ADR 0008 (network), ADR 0011 (fleet) and ADR 0012
> (runway category, Home fleet) and ADR 0014 to 0016 (round 4: hubs, audits, route prices) first.
> Write **ADR 0017** (operations context) as the first commit and record there any decision that
> differs from this brief. ADR 0014 to 0016 are taken by round 4.

## Changes since round 4 (read first)

Round 4 (hubs and route buying, `docs/next/hubs-route-buying-brief.md`) changed the ground this
brief stands on:

- **Routes start at a hub.** Every route opened from round 4 on has a `hubId` (older routes have
  null). Operations keeps `hubId` on `RouteMarket` (from the additive `hubId` on `RouteOpened`) so
  results can later be grouped per hub; a null `hubId` is allowed.
- **The route price carries a discount per hub.** Network charges `grossCost` minus
  `discountPercent`, and the discount shrinks with every route opened at that hub. This is the
  purchase price of a route and stays in Network; Operations does not touch it. It is not a fare.
- **One demand formula, not two.** Network's `DemandEstimator` (used by the paid audit in round 4)
  is a placeholder. In phase 7 the demand formula moves into Operations (`RouteDemand`, below), and
  the **audit moves into the operations context** too: `POST /api/network/audits` is replaced by an
  Operations audit that uses the same formula as settlement. Network keeps serving old audit
  snapshots read-only until the frontend has switched; the network audit endpoints are removed in
  a later step (record the deprecation in ADR 0017 and an ADR 0015 amendment).
- **Audits and simulations cost money.** The reference game charges for audits and price
  simulations (research can later lower those costs), so ours are **paid** through the wallet saga
  too: see "Paid audit and simulation" below.
- **Market size** now comes from World's `annualPassengers` (added in round 4 by World `V3`), so no
  new stored column is needed.

Phase 6a gave players aircraft that fly a number of weekly rotations on a route, but no flight
earns anything yet. Phase 7 makes flying pay: passengers want to travel on each route in each
seat class, the player sets ticket prices, and once per game day the flown seats turn into
revenue and running costs, which move money in the wallet. The Home screen shows yesterday's
profit.

## Where the game mechanics come from

As for fleet, we read how an established airline-management game explains these mechanics, to
pick rules players will recognise. These are notes in our own words. Our formulas, numbers,
names, wording and look are our own: copy no text, numbers, screens or names from these sources.

| Source | Fetched? | What we took from it |
|---|---|---|
| LevelWinner guide to Playrion's *Airlines Manager* (2022) | yes | Ticket prices are set automatically when a route gets its seat mix, and the player can change them later in a price screen, by hand or from an audit's suggestion, with an optional simulation of the effect first. Every route has demand in all three classes. Too many aircraft on one route leaves some nearly empty, and those lose money. Ticket income is the main revenue. Running costs are staff, maintenance (bigger aircraft cost more), fuel (depends on the model), research and loan repayments. Flights go into a weekly calendar. Gives no formulas or numbers. |
| help.airlines-manager.com, home page | yes | Used to find the category pages. |
| Category "Managing my airline network" | yes (category page; articles: how the network works, open a route, schedule flights, the typical-week view) | Flights are planned per aircraft on a weekly grid, and high aircraft use is the goal. "Remaining demand" is demand minus all seats offered on the route. A small positive margin is healthy. A negative margin means empty seats, and a positive one means room for more flights. A weekly chart compares offer and demand per class and flags oversupply and unmet demand with colours. The minimum route length is 100 km. |
| Category "Ensuring my profitability thanks to marketing" | yes (category page; articles: managing prices and demand (web), managing prices (mobile), internal audit; a video tutorial page with almost no text) | Each class on each route has its own price. A higher price means lower demand. The "ideal" price is the one that earns the most if all demand at that price is carried, and pricing below it is discouraged. An audit shows the ideal price, the demand at that price and the expected turnover, with a reliability that fades over time. A simulation tries a price without applying it. Price changes cost a little money and have a cooldown. |
| Category "Managing my finances" | yes (category page; articles: accounting, cash flow, cash-flow forecast, crisis management) | Revenue is earned only on passengers actually carried. Per-flight costs are fuel, airport fees and other costs, which grow with passengers and service level. Wages and maintenance are daily costs, and rent and loans are weekly. The headline figure is a daily profit: the previous day's revenue minus that day's costs minus one seventh of the weekly items. Route and hub screens compare one day's profit with the day before. An airline left alone too long has its aircraft parked. |
| Pages not read | – | The mobile network and scheduling articles, video-only tutorials, the loan articles, R&D and lab pages, and the hub and aircraft-purchase articles (already covered by the fleet brief). None is needed for phase 7. |

No fetch failed. The help pages give no demand formula and no refresh rate, so both below are ours.

**Our design choices, based on those notes:**

- **Demand is a rate** (passengers per game week, each way, per class), not a pool that flights
  drain. It depends on the two airports' market sizes, the distance and the price. It is derived
  and never ticks.
- **Fares** per route and class. They start at a **reference fare** (the revenue-maximising price,
  our version of "ideal") and the player can change them, with a cooldown. A **price simulation**
  and an **audit** that reveals the ideal price are both **paid** through the wallet (reason
  `route.simulation`, our fee), as in the reference game; research that lowers the fee is later.
- **Supply** = seats × weekly rotations of every aircraft assigned to the route (from Fleet).
- **Oversupply penalty:** passengers are shared across all seats offered, and costs are paid per
  seat flown. An oversupplied route therefore runs half-empty aircraft whose costs exceed their
  revenue. The penalty comes from the formulas and needs no special rule (details below).
- **Daily settlement:** once per game day, revenue minus running costs for that day is booked and
  the net amount moves money in the wallet in **one** request. This is the Home "daily profit".
- **Deferred:** cargo, airline stars and service levels, staff and wages, loans, taxes,
  alliances, marketing campaigns, research that lowers audit and simulation fees, slot-by-slot
  timetables (6b), competition between players on the same airport pair, seasonal demand.

## Bounded contexts and ownership

| Concept | Owner | Why |
|---|---|---|
| **Market size** of an airport (1..10) | **World**, derived from `annualPassengers` (round 4) | Like the runway category, it is a pure function of stored airport data, so nothing new is stored. |
| Route lifecycle (open, close, cost) | **Network** (unchanged) | – |
| Aircraft, cabin, assignment, rotations | **Fleet** (unchanged, one additive event field set) | – |
| **Route market** (demand per class, fares, cooldown) | **Operations**, new aggregate `RouteMarket` | Pricing and demand are about selling seats on a route, not about owning the route or the aircraft. If Network owned prices it would need Fleet's supply, and if Fleet owned revenue it would need Network's fares. A third context reads both through events and keeps both of them simple. |
| **Daily result** (revenue, costs, profit of one game day) | **Operations**, aggregate `DailyResult` | It is the record of money earned, so it must be stored and must be idempotent. |
| **Demand estimate, ideal-price audit, price simulation** | **Operations** (moved from Network's round 4 `DemandEstimator`) | One demand formula for audits, simulations and settlement. Two formulas would show the player one number and pay another. |
| Money | **Wallet** | Only through `wallet.CreditRequested` / `wallet.DebitRequested` (ADR 0006). |

We rejected two options. **Network as owner:** Network would depend on Fleet's events, and the
Route aggregate would grow every pricing rule. **Fleet as owner:** revenue is a route-level fact
(passengers are shared by all aircraft on a route), so Fleet would need a route-level aggregate
anyway.

New ubiquitous language (add to section 3): **Market size**, **Route market**, **Demand** (weekly,
per class, each way), **Fare**, **Reference fare**, **Offered seats**, **Load factor**,
**Daily result**, **Game day**, **Settlement**.

## Upstream changes (all additive, v1 stays)

1. **World:** no migration (`V3` is taken by round 4's countries and yearly passengers). A pure
   rule `MarketSizeRule` in `world.domain.model` derives `MarketSize` 1..10 from `annualPassengers`
   (thresholds in config, like `TrafficStarsRule`). `AirportResponse` gains `marketSize` (int).
   This is an ADR 0014 amendment.
2. **Network:** `network.RouteOpened` gains `fromMarketSize` and `toMarketSize` (int), next to the
   round 4 `hubId`. Network
   already loads both airports through its world ACL inside the player's request, so it snapshots
   these two values the same way it snapshots coordinates. **Why not let Operations ask World?**
   ADR 0011 found that a Kafka listener or a job has no player token to forward, and settlement
   runs in a job. Carrying the values on the event avoids that problem. `RouteOpened` events
   published before phase 7 lack the fields, so Operations treats a missing value as 5.
3. **Fleet:** `fleet.AircraftAssigned` gains `economy`, `business`, `first`, `cabinUnits`,
   `cruiseKmh`, `roundTripMinutes` and `distanceKm`. The cabin cannot change while an aircraft is
   assigned (ADR 0011), so this one event carries everything Operations needs for as long as the
   assignment lasts. `AircraftUnassigned` ends it. No new event type is needed.

Each change gets a Testcontainers or contract test on the producer side. Consumers already ignore
unknown fields.

## Service

| Item | Value |
|---|---|
| Service | `services/operations-service`, package `com.airlinemanager.operations` |
| Port | 8088 |
| Schema | `operations` (`currentSchema=operations`) |
| Gateway | `/api/operations/**` → operations-service |
| Topics it owns | `operations.market.events.v1`, `operations.result.events.v1` (3 partitions in dev), key `playerId` |
| Consumes (group `operations-service`) | `network.route.events.v1` (`RouteOpened`, `RouteClosed`), `fleet.aircraft.events.v1` (`AircraftAssigned`, `AircraftUnassigned`), `world.world.events.v1` (`GameWorldStarted` → `game_clock`), `wallet.wallet.events.v1` (answers to its own requests) |
| Sends | `wallet.CreditRequested` (reason `flight.revenue`) and `wallet.DebitRequested` (reason `flight.loss`) to `wallet.wallet.commands.v1`, through its own outbox |
| Calls (sync) | none |

The section 12 checklist applies.

## Domain model

### Pure functions (domain services, no state)

All numbers are ours and tunable in ADR 0017. Money is whole CASH (`long`) and never `double`.
Use `BigDecimal` or integer arithmetic with explicit rounding (round half down in the player's
favour for costs, and down for revenue).

- **Distance factor** `f(d)`: 1.0 up to 1,500 km. From there it falls linearly to 0.6 at 8,000 km
  and stays at 0.6 beyond. Long routes have fewer travellers, but each pays more.
- **Base weekly demand, each way** at the reference fare:
  `economy = 60 × fromSize × toSize × f(d)`, `business = economy × 12 %`, `first = economy × 3 %`
  (rounded down). Two size-10 airports 1,000 km apart give 6,000 / 720 / 180.
- **Reference fare** (CASH): `economy = 40 + 0.09 × distanceKm`, `business = 2.6 × economy`,
  `first = 4.5 × economy`, rounded to a whole unit.
- **Demand at a fare** (linear, per class): `demand(p) = base × max(0, 2 − p / ref)`. At the
  reference fare demand equals base. At 2 × ref nobody flies, and at half the fare demand is 1.5 ×
  base. Revenue `p × demand(p)` peaks exactly at `p = ref`, so the reference fare is the
  "best price if every passenger is carried". A higher fare only pays off when seats are short.
  Allowed fares: `ref / 2 <= p <= 2 × ref` (`operations.fare_out_of_range`).
- **Offered seats per week, each way, per class** = Σ over assigned aircraft of
  `seats(class) × weeklyRotations`. Each rotation flies once in each direction, and the two
  directions are symmetric.
- **Carried passengers** per class = `min(demand(fare), offeredSeats)`. **Load factor** per class
  = carried / offered. Every aircraft on the route gets the same load factor: passengers are shared
  by seats, not by aircraft.
- **Revenue per week** = Σ classes `2 × carried × fare` (both directions).
- **Running costs per week, per aircraft**:
  - flight-hour cost = `30 × cabinUnits × flightHours`, where
    `flightHours = 2 × weeklyRotations × distanceKm / cruiseKmh`. This covers fuel and crew. It is
    paid for every seat flown, empty or not.
  - departure fee = `250 × 2 × weeklyRotations`.
  - passenger handling = `6 × carried passengers` (both directions).
  - maintenance reserve: none in 7. Checks are already paid through Fleet. A wear surcharge is a
    later option.
- **Oversupply in numbers:** when offered seats exceed demand, the load factor falls, revenue
  stops growing and the flight-hour cost keeps growing with every extra aircraft. A KS-40 that is
  full between two large airports 350 km apart earns about 1,000 per leg after costs. With the
  route oversupplied two to one, the same leg loses money. The simulation endpoint shows this
  before the player commits.

### Aggregate `RouteMarket` (`RouteId`, one per open route)

| Field | Notes |
|---|---|
| `routeId`, `playerId`, `hubId` | from `RouteOpened` (`hubId` null for routes opened before round 4) |
| `distanceKm`, `fromSize`, `toSize` | snapshot from `RouteOpened` |
| `fares` | `Fares(economy, business, first)` value object, starting at the reference fares |
| `faresChangedAt` | game instant; the cooldown is **one game day** (`operations.fare_change_cooldown`) |
| `status` | `OPEN` → `CLOSED` (from `RouteClosed`, or a tombstone when the route is unknown, as in home-view and fleet) |

Methods: `open(...)` (factory), `changeFares(fares, gameNow)`, `close()`. Fares are not charged
for in 7. Domain events: `RouteMarketOpened` (internal) and `FaresChanged` (published).

### Supply replica `AssignedAircraft` (not an aggregate; table `assigned_aircraft`)

`aircraftId` PK, `playerId`, `routeId`, seats per class, `cabinUnits`, `cruiseKmh`,
`weeklyRotations`, `assignedAt` (game instant). It is upserted by `AircraftAssigned` and deleted
by `AircraftUnassigned`. The **assignment history** needed to settle a day where an aircraft was
assigned only part of the time is kept in `assignment_segment(aircraft_id, route_id, …,
from_game, to_game NULL)`: closed on unassign, opened on assign. Fleet already guarantees that
`AircraftUnassigned` comes before `AircraftAssigned` on a reassign (ADR 0011), and the `playerId`
key keeps them in order.

### Aggregate `DailyResult` (id = `(playerId, gameDay)`)

| Field | Notes |
|---|---|
| `playerId`, `gameDay` | `gameDay` = the game date (`LocalDate` in game time) |
| `lines` | one `RouteDayLine(routeId, passengers per class, revenue, costs)` per route flown that day (child entities) |
| `revenue`, `costs`, `profit` | totals; `profit = revenue − costs` (may be negative) |
| `carriedLoss` | unpaid loss carried in from earlier days (below) |
| `requestId` | deterministic: UUID v5 from `operations:<playerId>:<gameDay>`, so a recomputed day never pays twice; Wallet de-duplicates by `requestId` (ADR 0006) |
| `status` | `PENDING_PAYMENT` → `SETTLED` or `UNPAID` |

Rules:

- A day's figures are **derived** from the stored segments, fares and market snapshot. Each weekly
  formula is applied pro rata to the share of the game day the segment covered (`/ 7`, then
  × covered fraction). Fare changes take effect from the next game day: the day uses the fares that
  were valid when it started (`fares_history` keeps them). This keeps the derivation reproducible.
- **Net amount** `n = profit − carriedLoss`. If `n > 0`: `wallet.CreditRequested(CASH, n,
  "flight.revenue")`. If `n < 0`: `wallet.DebitRequested(CASH, −n, "flight.loss")`. If `n == 0`: no
  request, and the day is `SETTLED` at once.
- `WalletDebitRejected` (`wallet.insufficient_funds`) → `UNPAID`, and the loss is **carried** into
  the next day's `carriedLoss`. The balance never goes negative, and nothing is lost. A loan system
  later replaces this. A credit is never rejected.
- `WalletCredited` / `WalletDebited` with the day's `requestId` → `SETTLED`. These are guarded by
  request id and idempotent, like `Route` and `Aircraft`.
- Domain events: `DailyResultComputed` (internal), `DailyResultSettled` (published),
  `DailyResultUnpaid` (published, so Home can warn).

### Settlement job (derived from game time, no per-flight ticking)

- A job (`app.operations.settlement-interval`, default 30 s) reads the cached game clock and, for
  each player with an open market or a segment, settles every **complete** game day after the
  last settled one, oldest first, one `DailyResult` per transaction. It catches up at most **7 game
  days**. Older days are skipped and logged (the aircraft "sat idle", our light version of the
  crisis rule).
- An advisory lock on `operations.settlement:<playerId>` plus the unique `(player_id, game_day)`
  key make the job safe on several replicas.
- At speed 60 one game day is 24 real minutes, so a player sees about 60 results a day. That is one
  wallet request per player per game day, never one per flight.
- **What is stored and what is derived:** stored are the market snapshot, fares and their history,
  assignment segments and daily results (money moved). Derived are demand at any fare, offered
  seats, load factor, the live "today so far" estimate and the simulation.

## Integration events (add to ARCHITECTURE.md section 7)

| Event | Topic | Payload |
|---|---|---|
| `operations.FaresChanged` | `operations.market.events.v1` | `routeId`, `playerId`, `economy`, `business`, `first`, `effectiveFromGameDay` |
| `operations.DailyResultSettled` | `operations.result.events.v1` | `playerId`, `gameDay`, `revenue`, `costs`, `profit`, `passengers`, `routes` (count) |
| `operations.DailyResultUnpaid` | `operations.result.events.v1` | `playerId`, `gameDay`, `amount`, `reason` (`wallet.insufficient_funds`) |

Wallet commands carry reason `flight.revenue` or `flight.loss`, and `requestId` = the day's
deterministic id. Add the consumer rows for `operations-service` on all four topics.

## Projection into home-view

- `home_operations(player_id PK, game_day, revenue, costs, profit, unpaid, event_at)`. It is updated
  by `DailyResultSettled` and `DailyResultUnpaid`, keeps the **latest** game day only (an older day
  arriving late is ignored, as with `event_at` today), and uses the inbox by `eventId`.
- **Contract:** additive `"operations": { "gameDay": "2066-09-12", "revenue": 0, "costs": 0,
  "profit": 0, "unpaid": false }` on `GET /api/home/me`, `null` until the first result. Record it as
  an amendment to section 6 in ADR 0017 (or a home-view ADR).
- Wallet balances already reach Home through wallet events. Nothing else changes.

## Paid audit and simulation

- Same saga as Network's audits: `PENDING_PAYMENT` → `COMPLETED` or `CANCELLED`, a payment
  timeout and a late-debit refund (`wallet.CreditRequested`, reason `simulation.refund`).
  Aggregate `MarketStudy` (kind `AUDIT` or `SIMULATION`).
- Fee (our default, in config): a simulation costs `5,000`; an audit costs `10,000 × trafficStars`
  of the destination, as in round 4, so the price does not change for the player when the audit
  moves. Research that lowers the fee is later.
- The result is a snapshot computed with the same `RouteDemand` and fare functions as settlement.

## HTTP API (operations-service)

| Method | Path | Result |
|---|---|---|
| `GET` | `/api/operations/routes` | the player's open markets: fares, reference fares, demand at current fares, offered seats and load factor per class, estimated daily profit |
| `GET` | `/api/operations/routes/{routeId}` | the same for one route, plus each assigned aircraft's share of the estimate |
| `PUT` | `/api/operations/routes/{routeId}/fares` `{economy, business, first}` | `200` with the new market view. Errors: `operations.fare_out_of_range`, `operations.fare_change_cooldown`, `operations.route_market_not_found` (404), `operations.route_closed` |
| `POST` | `/api/operations/routes/{routeId}/simulations` `{economy, business, first}` | `202` `{ simulationId, status, cost }`; paid (wallet reason `route.simulation`); then `GET /api/operations/simulations/{id}` gives the market view for those fares. State is not changed |
| `POST` | `/api/operations/audits` `{from, to}` | `202`; paid (reason `route.simulation`); the result adds the ideal price per class, demand at it and the expected turnover, with the game day it was taken (it ages). Replaces `POST /api/network/audits` |
| `GET` | `/api/operations/results?days=7` | the last daily results, newest first, with lines per route |

`playerId` comes only from the JWT. Another player's route answers `404`.

## Frontend

A `features/operations` slice: an `/operations` page (Home's Finance or Operations button). Per
route it shows a bar chart of offered seats against demand per class, coloured for oversupply,
healthy and unmet demand in our own palette. It has fare inputs with live simulation (debounced),
the cooldown countdown and a 7-day results table. Home shows a **daily profit** chip (green or red,
with an "unpaid" warning) next to the currency bar.

## Tests expected

- **Domain:** distance factor and demand at each boundary, the reference fare as the revenue peak
  (a property test), fare bounds and cooldown, load factor sharing, pro-rata day split, net amount
  with carried loss, settlement guards (late, duplicate and unknown request ids).
- **Application with fakes:** route opened → market; aircraft assigned and unassigned → segments;
  a day with a reassign mid-day; credit, debit, debit rejected → carried loss; catch-up limit.
- **Integration:** settlement saga against a fake wallet, replicas from network and fleet events,
  home-view `home_operations` projection, and World's derived `marketSize` response field.
- **Smoke:** open LHR → CDG, buy a KS-40, assign maximum rotations, wait one game day (24 real
  minutes at speed 60): a `flight.revenue` credit appears and Home shows a positive profit. Assign a
  second and third KS-40 so the route is oversupplied: the estimated daily profit drops and a later
  day shows a loss or a smaller profit.

## Building it with three agents in parallel

Freeze before anyone starts and copy into all three prompts: the three upstream additive fields
(`marketSize` on `AirportResponse`, the market sizes on `RouteOpened`, and the supply fields on
`AircraftAssigned`), the operations event payloads, the HTTP API above and the Home `operations`
block.

| Agent | Branch | Owns | Depends on |
|---|---|---|---|
| **1: operations-service** | `feat/operations-service` | ADR 0017 and the whole new service: domain formulas, `RouteMarket`, `DailyResult`, replicas, settlement job and wallet saga, API, compose, gateway, CI. Builds its replicas against the frozen event fields, with tests that use hand-written envelopes | frozen contracts only |
| **2: upstream + home-view** | `feat/operations-upstream` | World `MarketSizeRule` + `AirportResponse.marketSize` (ADR 0014 amendment), Network audit endpoints deprecated (ADR 0015 amendment), Network `RouteOpened` market sizes (ADR 0008 amendment), Fleet `AircraftAssigned` supply fields (ADR 0011 amendment), home-view `home_operations` + Home `operations` block | frozen contracts only |
| **3: frontend** | `feat/operations-ui` | `features/operations` slice, `/operations` route, simulation-driven fare form, results table, Home profit chip | frozen HTTP contract; mock API in Vitest |

Agent 2 touches three services, but only with small additive changes. They can be split into
separate commits per service, so the integrator can review each one. Expected merge conflicts:
`ARCHITECTURE.md`, `docker-compose.yml`, gateway routes, `.github/workflows/ci.yml`, and the
frontend `paths.ts` / `ActionDock`. Merge in the order 1 → 2 → 3, then check every frozen
contract field by field.

## Out of scope for phase 7

Cargo, staff and wages, the Airline aggregate, loans (they would replace `carriedLoss`),
taxes, alliances, research that lowers audit and simulation fees, marketing campaigns, airline stars and service levels,
competition between players, seasonal or event-driven demand, slot-by-slot timetables (6b) and
leasing rent.
