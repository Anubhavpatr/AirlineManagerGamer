# Brief: round 7 (phase 7): operations and revenue

> Status: **implemented in round 7** (ADR 0017, 0023, 0024; merged, CI pending). This was the frozen contract for round 7, and Agent 4 checked
> the merged code against it. It replaces `docs/next/operations-revenue-brief.md` where the two
> differ (that file was written before rounds 5 and 6; keep it as background). Read
> `ARCHITECTURE.md` (sections 3, 5, 6, 7, 12, 13) first, then ADR 0006 (wallet), ADR 0008
> (network), ADR 0011 (fleet), ADR 0014 to 0016 (hubs, audits), ADR 0018 (outbox relay),
> ADR 0019 (database coordination), ADR 0020 and 0021 (delivery, sale, weekly calendar) and
> `docs/next/feature-inventory.md` (features 9 to 13, 22).
> ADR numbers: **0017** (Agent 1, operations context, reserved since round 4), **0023**
> (Agent 2, upstream changes and Home), **0024** (Agent 3, frontend).

## Why

Aircraft now arrive, fly a weekly calendar and can be sold, but no flight earns anything. Phase 7
makes flying pay: each route has demand per seat class, the player sets fares, every departure in
the calendar carries passengers, and once per game day the result moves money in the wallet. Home
shows the last day's profit.

## Sources

These Help Center pages (Playrion's *Airlines Manager*, English) were read again in depth for this
brief on 2026-12-12. Everything below is in our own words. We copy no text, numbers, names or
visuals, and every number in this brief is our own.

| Page | Loaded? | What we took from it (our words) |
|---|---|---|
| `knowledge-base/internal-audit` | yes | An audit gives, per class, an "ideal" price, the demand at that price and the turnover if all of it is carried. The ideal price is a guide and pricing below it is discouraged. An audit grows less reliable with time and with changes to the airline. A paid simulation tries prices without applying them and does not affect flights. After a price change there is a waiting period before the next one. No formula for demand, ideal price or decay. |
| `knowledge-base/web-how-to-better-manage-my-routes-prices-and-demand` | yes | Demand is per route and per class and moves with prices (and with airline characteristics). "Remaining demand" is demand not covered by scheduled seats. Turnover is shown as if all demand were carried. A price change costs a fee that grows with the route. No formula. |
| `knowledge-base/mobile-how-to-better-manage-my-routes-prices` | yes | The same screen on mobile: current price, demand, remaining demand and the best turnover per class; the simulated values are shown before confirming. |
| `knowledge-base/web-tutorial-manage-your-route-rates` | video only | Nothing used. |
| `knowledge-base/how-does-my-accounting-work` | yes | The headline daily figure is the previous day's revenue minus that day's payroll and maintenance minus one seventh of each weekly charge. A 7-day average of it drives stars and ranking. Taxes are weekly, in brackets. |
| `knowledge-base/cash-flow` | yes | Money movements of the last two days; flights of one day can be grouped into one line. Nothing on running out of cash. |
| `knowledge-base/how-does-the-cash-flow-forecast-work` | yes | Yesterday, today and tomorrow: turnover, flight costs, marketing (audits), loans, purchases and sales, other. Explicitly an estimate. |
| `knowledge-base/crisis-management` | yes | An airline left alone for some days has its aircraft parked. Advice only: keep remaining demand near zero, audit routes, borrow. Nothing on negative cash. |
| `knowledge-base/886` (bank loans) | yes | Loans with a daily-changing rate and weekly repayments. Out of scope for round 7. |
| `knowledge-base/web-how-does-ams-airline-network-work` | yes | Routes show gross turnover, net profit, remaining offer and a day-over-day arrow. Per-flight "other costs" depend on an expenses setting, on passengers carried (empty seats cost) and on wear. No cost formula. |
| `knowledge-base/mobile-how-does-ams-airline-network-work` | yes (second try, from the category link; the first, hand-built URL gave 404) | Hub and route lists show the previous day's income and result (income minus flight cost: taxes, fuel, other) and a trend arrow. |
| `knowledge-base/schedule` | yes | Keep aircraft use above 90 %; leave a small margin of demand above offer; negative remaining demand means empty seats. |
| `knowledge-base/4871` (typical week) | yes | Per route a weekly chart of offer against demand per class, coloured from "fine" to "offer above demand" or "demand unmet", with the aircraft serving each day. No formula. |
| `knowledge-base/maintenance-how-to-maintain-my-aircraft` | yes | The daily maintenance cost is the check spending of a recent window spread per day. Our checks are already paid through Fleet. |
| `knowledge-base/information-boards` (Home widgets) | yes | Home shows the previous day's finances and 7-day trends of results. |
| `knowledge-base/stars-characteristics` | yes | Stars follow the 7-day average of the daily result. Passenger characteristics (comfort, punctuality, price attractiveness and others) and an "expenses" setting change demand, fares and per-flight costs. No formula. Phase 8. |
| `knowledge-base/iata-how-to-manage-my-staff`, `iata-how-to-hire-staff` | yes | Buying assets brings in costly temporary staff; hiring them permanently saves a daily cost. No wage formula. Later phase. |
| `knowledge-base/iata-what-is-the-current-agency-workers-penalty` | **failed** (HTTP 500) | Not used. |
| Other video tutorials (opening a route, scheduling, buying an aircraft, express loans) | video only | Not used. |

Each rule is marked **(source)** when it comes from these notes and **(ours)** when it is our
design. Where the source gives no formula, the formula is always ours.

## Rules that every new piece of code follows (acceptance criteria)

The round 5 rules (`docs/next/multi-instance-hardening-brief.md`, ADR 0018, ADR 0019), unchanged.
Agent 4 checks each one.

- **R1.** Coordination lives in the database only. Load an aggregate you change with
  `PESSIMISTIC_WRITE`. Claim work rows with `FOR UPDATE SKIP LOCKED`. Use an advisory **xact** lock
  for a first insert. Never `synchronized`, Java locks, in-memory shared state, `@Version` or
  session advisory locks.
- **R2.** No network call inside a transaction. Round 7 adds no synchronous remote port; if one
  turns out to be needed, it gets `@RemoteCall` and the runtime guard and is called before the
  transaction.
- **R3.** Every retry is bounded and spread out. Events and wallet commands go through the outbox
  only (`DomainEventPublisher`); never `KafkaTemplate` from application or web code. New listeners
  use the existing error handler (5 attempts, then the DLT) and the inbox (`processed_event`).
- **R4.** Each mini transaction does one thing. A class that takes more than one lock documents its
  lock order in its Javadoc. Every new lock site gets a row in the ADR 0019 lock inventory, and
  every new job a row in its jobs table.
- **Jobs.** Every scheduled job takes a `JobLeases` lease, claims rows with
  `FOR UPDATE SKIP LOCKED` in batches of at most 25, re-checks each claimed row in the domain,
  releases the lease in `finally`, and is registered with `JobSchedules.jitteredInitialDelay`. No
  bare `@Scheduled`.
- **Frontend.** Every response is parsed with a `zod` schema in the api module (types from
  `z.infer`, additive fields `.optional()`). All server state goes through React Query, with keys
  in one `<feature>Keys` object, invalidation after mutations and polling only through
  `refetchInterval` with a stop condition (`usePollUntilSettled`). Rules live in plain, tested
  functions. Tests use `shared/testing/render.tsx`.
- **Schema and events.** New Flyway migrations with the numbers below; never edit an applied one.
  Each new event goes into ARCHITECTURE.md section 7 (context table, topics, catalogue, consumer
  table) with its payload record, and follows the versioning rules there (additive optional field
  keeps v1).

## Migrations (frozen numbers)

| Service | Migration | Owner |
|---|---|---|
| operations (new) | `V1__create_operations.sql` (markets, fares history, flown-aircraft replica, daily results and lines, market studies, `outbox_event` with the relay columns, `processed_event`, `job_lease`) | Agent 1 |
| network | `V7__route_market_sizes.sql` (`from_market_size`, `to_market_size` on `route`, nullable) | Agent 2 |
| home-view | `V8__home_operations.sql` | Agent 2 |
| world, fleet, wallet | none | – |

## A. Upstream, additive (Agent 2, ADR 0023)

1. **World.** (ours) A pure `MarketSizeRule` derives `marketSize` 1..10 from `annualPassengers`
   (thresholds in `app.world.market.*`, like `TrafficStars`). `AirportResponse` gains `marketSize`.
   No migration.
2. **Network.** `network.RouteOpened` v1 gains `fromMarketSize` and `toMarketSize` (int, additive).
   Network already loads both airports through its world ACL before the transaction (R2), so it
   stores the two sizes on the route (`V7`) when the route is requested and publishes them when it
   opens. Routes from before round 7 publish nothing new; Operations treats a missing size as 5.
   (Why on the event: a listener or a job has no player token to call World with, ADR 0011.)
3. **Fleet.** `fleet.AircraftAssigned` v1 gains `economy`, `business`, `first`, `cruiseKmh`,
   `roundTripMinutes` and `distanceKm` (additive; `departures` was added in round 6). The cabin
   cannot change while assigned, so one event carries everything Operations needs until
   `AircraftUnassigned`. A schedule change re-publishes `AircraftUnassigned` then
   `AircraftAssigned` (round 6), so the replica always has the current week. `AircraftSold` needs
   no handling: only an unassigned aircraft can be sold.
4. **Home** (`V8`): `home_operations(player_id PK, game_day, revenue, costs, profit, unpaid,
   event_at)`, updated by `DailyResultSettled` and `DailyResultUnpaid`, latest game day only (an
   older day is ignored), inbox by `eventId`, the existing projection lock approach. `GET
   /api/home/me` gets the additive block `"operations": { "gameDay", "revenue", "costs", "profit",
   "unpaid" }`, `null` until the first result.

Each producer change gets a contract test of its payload (valid with and without the new fields).

## B. Operations service (Agent 1, ADR 0017)

| Item | Value |
|---|---|
| Service | `services/operations-service`, package `com.airlinemanager.operations` |
| Port / schema / gateway | 8088 / `operations` / `/api/operations/**` |
| Topics it owns | `operations.market.events.v1`, `operations.result.events.v1`, key `playerId` |
| Consumes (group `operations-service`) | `network.route.events.v1` (`RouteOpened`, `RouteClosed`), `fleet.aircraft.events.v1` (`AircraftAssigned`, `AircraftUnassigned`), `world.world.events.v1` (`GameWorldStarted` → cached game clock), `wallet.wallet.events.v1` (answers to its own requests only) |
| Sends | `wallet.CreditRequested` (`flight.revenue`, `study.refund`) and `wallet.DebitRequested` (`flight.loss`, `route.study`) through its own outbox |

Section 12's checklist applies: `settings.gradle.kts`, `docker-compose.yml`, gateway route, CI.

### Rules (all numbers ours, tunable in `app.operations.*`, recorded in ADR 0017)

- **(source)** Demand is per route and per class and falls as the fare rises. **(ours)** Demand is a
  rate (passengers per game week, each way, per class), derived, never stored, never drained:
  - distance factor `f(d)` = 1.0 up to 1,500 km, then linear down to 0.6 at 8,000 km, 0.6 beyond;
  - base weekly demand at the reference fare: `economy = 60 × fromSize × toSize × f(d)`,
    `business = 12 %` and `first = 3 %` of economy (rounded down);
  - reference fare: `economy = 40 + 0.09 × distanceKm`, `business = 2.6 ×`, `first = 4.5 ×` economy,
    rounded to a whole unit;
  - demand at fare `p`: `base × max(0, 2 − p / ref)`; allowed fares `ref / 2 ≤ p ≤ 2 × ref`
    (`operations.fare_out_of_range`).
- **(source)** The "ideal" price earns most if all demand is carried. **(ours)** With the linear
  curve, revenue `p × demand(p)` peaks exactly at the reference fare, so the audit's ideal price is
  the reference fare (a property test proves the peak).
- **(source)** A fare change has a waiting period. **(ours)** Cooldown of one game day
  (`operations.fare_change_cooldown`). **(source)** A fare change costs a fee; **(ours)** free in
  round 7 (the fee needs a saga per change; recorded as deferred in ADR 0017). New fares apply from
  the next game day.
- **(ours, from the 6b calendar)** **Flights are the calendar's departures.** A departure at minute
  `m` of the week flies on the game day `m / 1440` (Monday = 0), both legs counted on that day.
  Offered seats per class on a game day = Σ over the route's assigned aircraft of
  `seats(class) × departures that day`. Daily demand = weekly demand / 7.
- **(source)** Passengers are carried only up to demand; empty seats cost money. **(ours)**
  carried per class and day = `min(daily demand at the fare, offered seats)`, shared by load factor
  across all aircraft on the route (each gets the same load factor).
- **(ours)** Daily revenue = Σ classes `2 × carried × fare` (both legs). Daily costs per aircraft:
  flight-hour cost `30 × cabinUnits × flightHours` with `flightHours = 2 × departures × distanceKm
  / cruiseKmh`; departure fee `250 × 2 × departures`; handling `6 × carried passengers`. Money is
  whole CASH (`long`), revenue rounded down, costs rounded half down. No staff, loans, taxes or
  maintenance cost in round 7 (checks are paid in Fleet).
- **(source)** The headline figure is a daily result of the previous day. **(ours)** One
  `DailyResult` per `(playerId, gameDay)`, computed after the game day ends, from the stored replica
  history (who was assigned with which departures during that day) and the fares valid at the
  start of that day. Reproducible: recomputing gives the same numbers.
- **(ours) Settlement.** Net `n = profit − carriedLoss`. `n > 0`: `wallet.CreditRequested(CASH, n,
  "flight.revenue")`. `n < 0`: `wallet.DebitRequested(CASH, −n, "flight.loss")`. `n = 0`: settled at
  once. `requestId` = UUID v5 of `operations:<playerId>:<gameDay>`, so a day never pays twice
  (Wallet de-duplicates by `requestId`). `WalletDebitRejected` → `UNPAID`, and the loss is carried
  into the next day (the balance never goes negative; loans replace this later). A credit is never
  rejected. Wallet answers are found by `requestId` under `PESSIMISTIC_WRITE`, idempotent.
- **(source)** An airline left alone gets parked. **(ours)** Settlement catches up at most **7 game
  days** per player; older days are skipped and logged.
- **(source)** Audits and simulations are paid. **(ours)** Aggregate `MarketStudy` (`AUDIT` or
  `SIMULATION`), the same saga as round 4's network audit (`PENDING_PAYMENT → COMPLETED |
  CANCELLED`, payment timeout job, late-debit refund `study.refund`), reason `route.study`. Fees:
  simulation `5,000`, audit `10,000 × trafficStars` of the destination (unchanged for the player).
  The result is computed with the same functions as settlement and records the game day it was
  taken. **(source)** It ages; **(ours)** the response carries `ageGameDays`, no decay formula.
  The network audit endpoints stay read-only for old audits and are marked deprecated (ADR 0015
  amendment by Agent 2); removal is a later round.

### Aggregates and storage

- `RouteMarket` (one per open route): `routeId`, `playerId`, `hubId` (nullable), `distanceKm`,
  `fromSize`, `toSize`, `Fares(economy, business, first)`, `faresChangedAt` (game instant),
  `OPEN → CLOSED`. Fare history in `fares_history(route_id, effective_from_game_day, …)`.
- Replica `flown_aircraft` (not an aggregate): one row per assignment segment
  `(aircraft_id, route_id, player_id, seats, cabin_units, cruise_kmh, distance_km, departures
  int[], from_game, to_game NULL)`, opened by `AircraftAssigned`, closed by `AircraftUnassigned`.
- `DailyResult` (id `(playerId, gameDay)`, unique key) with child `route_day_line` rows,
  `revenue`, `costs`, `profit`, `carriedLoss`, `requestId`, `PENDING_PAYMENT → SETTLED | UNPAID`.

### Jobs (R1, Jobs rule)

| Job | Lease | Interval (default) | Claim |
|---|---|---|---|
| `operations.settlement` | `operations.settlement` | 30 s (`app.operations.settlement-interval`) | players due a day: `settlement_cursor(player_id PK, last_settled_game_day)` rows `FOR UPDATE SKIP LOCKED LIMIT 25`; per claimed player one mini transaction per game day (insert `DailyResult`, unique key backstop, advance the cursor) |
| `operations.study-timeout` | `operations.study-timeout` | 15 s | pending studies past the timeout, `SKIP LOCKED`, ≤ 25 |

The first `settlement_cursor` row of a player is inserted under an advisory **xact** lock
(`operations.cursor:<playerId>`) by the first `RouteOpened` of that player.

### Events (frozen)

| Event | Topic | Payload v1 |
|---|---|---|
| `operations.FaresChanged` | `operations.market.events.v1` | `routeId`, `playerId`, `economy`, `business`, `first`, `effectiveFromGameDay` |
| `operations.DailyResultSettled` | `operations.result.events.v1` | `playerId`, `gameDay` (ISO date), `revenue`, `costs`, `profit`, `passengers`, `routes` |
| `operations.DailyResultUnpaid` | `operations.result.events.v1` | `playerId`, `gameDay`, `amount`, `reason` (`wallet.insufficient_funds`) |

### HTTP API (frozen)

| Method | Path | Result |
|---|---|---|
| `GET` | `/api/operations/routes` | per open market: `routeId`, `from`, `to`, `fares`, `referenceFares`, and per class `demandPerDay`, `offeredSeatsPerDay`, `loadFactor` (fraction 0..1), `estimatedDailyProfit`, `faresChangeableAt` |
| `GET` | `/api/operations/routes/{routeId}` | the same for one route plus `aircraft: [{ aircraftId, departuresPerWeek, estimatedDailyProfit }]` |
| `PUT` | `/api/operations/routes/{routeId}/fares` `{economy, business, first}` | `200` market view. Errors `operations.fare_out_of_range` (400), `operations.fare_change_cooldown` (409), `operations.route_market_not_found` (404), `operations.route_closed` (409) |
| `POST` | `/api/operations/routes/{routeId}/simulations` `{economy, business, first}` | `202 { studyId, status, cost }` |
| `POST` | `/api/operations/audits` `{from, to}` | `202 { studyId, status, cost }` |
| `GET` | `/api/operations/studies/{studyId}` | `{ studyId, kind, status, cost, gameDay, ageGameDays, result }`; `result` null until `COMPLETED` |
| `GET` | `/api/operations/results?days=7` | newest first: `{ gameDay, revenue, costs, profit, status, lines: [{ routeId, passengers, revenue, costs }] }` |

The player comes only from the JWT; another player's route or study is `404`.

## C. Frontend (Agent 3, ADR 0024)

- A `features/operations` slice and an `/operations` page, reached from Home's action dock.
- **(source)** Per route, an offer-against-demand chart per class, coloured. **(ours)** Our own
  palette and three levels: offer above demand, healthy (demand above offer by at most 10 %),
  demand unmet. The colour rule is a plain tested function.
- Fare inputs bounded to `ref / 2 .. 2 × ref`, the cooldown shown as game time, and a paid
  simulation (button, not live: it costs money) polled with `usePollUntilSettled` until
  `COMPLETED` or `CANCELLED`.
- A 7-day results table, and a Home **daily profit** chip (green or red, "unpaid" warning) from the
  additive `operations` block.
- `operationsKeys` for every key; invalidate Home and the wallet after studies complete.

## Ownership and files (disjoint)

| Agent | Branch | Owns |
|---|---|---|
| 1 | `feature/operations-service` | `services/operations-service/**`; `settings.gradle.kts`, `docker-compose.yml`, gateway route, CI matrix entries for the new service; ADR 0017; ARCHITECTURE.md section 3 (context row, language) and section 7 (operations rows); the ADR 0019 inventory and jobs rows for operations |
| 2 | `feature/operations-upstream` | world, network (`V7`), fleet and home-view (`V8`) changes; ADR 0023 plus the ADR 0008, 0011, 0014, 0015 amendments; ARCHITECTURE.md section 6 (Home contract) and the section 7 rows of the changed upstream events |
| 3 | `feature/operations-ui` | `frontend/web/**` only; ADR 0024; ARCHITECTURE.md section 6 frontend tree |

Each writes `docs/decisions/agent-<name>.md` and a `docs/decisions/DONE-<name>.md` with a
"not verified locally" list. Expected conflicts: ARCHITECTURE.md (different sections),
`docker-compose.yml` (Agent 1 only should touch it), the frontend action dock.

## Tests that CI must run

- Domain: distance factor and demand at each boundary; the reference fare as the revenue peak
  (property test); fare bounds and cooldown; departures per game day, including a week's last day;
  load-factor sharing; net amount with carried loss; settlement guards (late, duplicate, unknown
  request ids); the study saga.
- Application with fakes: route opened → market and cursor; assign, reschedule and unassign →
  segments; a day with a reschedule mid-day; credit, debit, rejected debit → carried loss; the
  7-day catch-up limit; the events each publishes.
- Testcontainers: two settlement-job instances settle each player-day exactly once; the wallet
  saga against a fake wallet; replicas from real network and fleet payloads; Home `home_operations`
  through Kafka; World `marketSize`; Network `RouteOpened` with and without sizes.
- ArchUnit: the round 5 rule classes apply to operations-service (copy the coordination and
  no-remote-call rules).
- Frontend: schema tests with a valid and an invalid sample per response; the colour rule; the
  fare bounds; the simulation poll stopping; the Home chip.
- e2e smoke, extended: after the round 6 steps, buy a second aircraft, assign it with departures
  every day, set `app.world` speed high in the e2e environment so a game day passes in seconds, and
  see a `flight.revenue` credit raise the cash and Home show a profit for that day.

## Out of scope

Fare-change fees, cargo, staff and wages, loans, taxes, stars and characteristics (phase 8),
alliances, research discounts, competition between players on one airport pair, seasonal demand,
removing the network audit endpoints.
