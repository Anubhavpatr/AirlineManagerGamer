# ADR 0017: Operations context: fares, demand, daily results and market studies

- Status: accepted
- Date: 2026-12-13
- Implements: section B of the round 7 brief (`docs/next/round-7-brief.md`, frozen).
- Builds on: [ADR 0006](0006-wallet-credit-debit.md) (wallet commands and answers),
  [ADR 0011](0011-fleet-context.md) (cabin units, cruise speed),
  [ADR 0015](0015-network-hubs-audits-and-pricing.md) (the paid audit saga),
  [ADR 0018](0018-outbox-relay-mini-transactions.md) (outbox relay),
  [ADR 0019](0019-database-coordination-and-job-leases.md) (locks, jobs),
  [ADR 0021](0021-weekly-calendar.md) (departures as minutes of the week).
  Upstream fields: ADR 0023 (Agent 2). Frontend: ADR 0024 (Agent 3).
- Decision log: `docs/decisions/agent-opsservice.md` (20+ decisions with the reasoning).

## Context

Aircraft are delivered, fly a weekly calendar and can be sold, but no flight earns anything.
Round 7 makes flying pay. The reference game's help pages (read for the brief, see its "Sources")
describe demand per route and class that falls with the price, an "ideal" price, a waiting period
between price changes, a daily result of the previous day and paid studies that age. They give no
formula. Each rule below is marked **(source)** when the idea comes from those notes and **(ours)**
when it is our design; every number is ours.

## Decision

### The service

A new bounded context **Operations**, `services/operations-service`, package
`com.airlinemanager.operations`, port 8088, schema `operations`, gateway `/api/operations/**`.
Hexagonal like every service; domain pure Java; JPA only; outbox for every event and wallet
command; inbox for every consumed event.

| | |
|---|---|
| Owns topics | `operations.market.events.v1`, `operations.result.events.v1` (key `playerId`) |
| Consumes (group `operations-service`) | `network.route.events.v1` (`RouteOpened`, `RouteClosed`), `fleet.aircraft.events.v1` (`AircraftAssigned`, `AircraftUnassigned`), `world.world.events.v1` (`GameWorldStarted`), `wallet.wallet.events.v1` (answers to its own requests) |
| Sends to Wallet | `wallet.CreditRequested` (`flight.revenue`, `study.refund`), `wallet.DebitRequested` (`flight.loss`, `route.study`) |
| Calls | World `GET /api/world/airports/{iata}` for audits only, `@RemoteCall`, before any transaction, with the caller's token |

### Model

- `RouteMarket` (aggregate, one per route): terms (distance, the two market sizes), current fares,
  `faresChangedAt` (game instant), `OPEN → CLOSED`, and its fare history (`fares_history`, child
  rows by the game day they apply from). A `RouteClosed` for an unseen route leaves a tombstone.
- `flown_aircraft` (replica, not an aggregate): one row per assignment segment, the cabin, cruise
  speed, distance and departures (`int[]` minutes of the week) and `[from_game, to_game)`.
- `DailyResult` (aggregate, id `(playerId, gameDay)`, unique key): one line per route flown,
  `revenue`, `costs`, `profit`, `carriedLoss`, `PENDING_PAYMENT → SETTLED | UNPAID`.
- `settlement_cursor` (job work row): last settled game day and the loss carried forward.
- `MarketStudy` (aggregate): `AUDIT` or `SIMULATION`, `PENDING_PAYMENT → COMPLETED | CANCELLED`.
- `game_clock`: the cached `GameWorldStarted` settings.

### Rules (numbers in `app.operations.*`)

- **(source)** Demand per route and class falls as the fare rises. **(ours)** Weekly demand each
  way at the reference fare: `economy = 60 × fromSize × toSize × f(d)`, business 12 %, first 3 % of
  economy (rounded down); `f(d)` = 1 up to 1,500 km, linear to 0.6 at 8,000 km, 0.6 beyond. Demand
  at fare `p`: `base × max(0, 2 − p / ref)`, per day `/ 7`, whole passengers (rounded down).
  Missing market sizes (routes from before round 7) are 5.
- **(source)** The ideal price earns most if all demand is carried. **(ours)** Reference fares
  `economy = round(40 + 0.09 × km)`, business `round(2.6 ×)`, first `round(4.5 ×)` the rounded
  economy fare (half up). With the linear curve revenue peaks exactly at the reference fare (a
  property test proves it). Allowed fares `ref / 2 ≤ p ≤ 2 × ref` (`operations.fare_out_of_range`).
- **(source)** A fare change has a waiting period. **(ours)** One game day
  (`operations.fare_change_cooldown`, `changeableAt` in the problem); new fares apply from the next
  game day; the same fares again are a no-op. **(source)** A change costs a fee; **(ours)** free in
  round 7 (deferred).
- **(ours)** Flights are the calendar's departures: minute `m` flies on the weekday `m / 1440`
  (Monday 0) at that minute, both legs counted on that game day, and counts for a segment when its
  game instant lies in `[from_game, to_game)`. A reschedule mid-day therefore counts the old week
  before the change and the new week after it.
- **(source)** Passengers only up to demand; empty seats cost. **(ours)** Carried per class and day
  `= min(daily demand, offered seats)`, shared by load factor (every aircraft on the route gets the
  same load factor). Revenue `Σ 2 × carried × fare`. Costs per aircraft
  `30 × cabinUnits × 2 × departures × km / cruiseKmh + 250 × 2 × departures`, per route
  `6 × passengers` (both legs); exact, rounded half down once per route line. No staff, loans,
  taxes or maintenance (checks are paid in Fleet).
- **(source)** The headline figure is a daily result of the previous day. **(ours)** One
  `DailyResult` per player and complete game day, from the stored segments and the fares valid at
  the start of that day: recomputing gives the same numbers. A day with no flights is recorded as
  zero and settled at once.
- **(ours) Settlement.** `net = profit − carriedLoss`: `> 0` credit (`flight.revenue`), `< 0` debit
  (`flight.loss`), `0` settled at once. `requestId` = UUID v5 of `operations:<playerId>:<gameDay>`
  (fixed namespace), so a day never pays twice. A rejected debit makes the day `UNPAID`
  (`DailyResultUnpaid`) and adds the loss to the cursor; the next settled day takes it. A credit is
  never rejected.
- **(source)** An airline left alone gets parked. **(ours)** At most 7 game days are caught up per
  player; older ones are skipped once with a WARN.
- **(source)** Audits and simulations are paid and age. **(ours)** Simulation 5,000; audit
  10,000 × the destination's traffic stars. The result is computed when the fee is paid, with the
  same functions as settlement, and records its game day; the API returns `ageGameDays`, no decay
  formula. Payment timeout 10 min real time (job every 15 s); a late debit is refunded once
  (`study.refund`).

### Events (frozen, payload records in `adapter.out.messaging`)

| Event | Topic | Payload v1 |
|---|---|---|
| `operations.FaresChanged` | `operations.market.events.v1` | `routeId`, `playerId`, `economy`, `business`, `first`, `effectiveFromGameDay` |
| `operations.DailyResultSettled` | `operations.result.events.v1` | `playerId`, `gameDay`, `revenue`, `costs`, `profit`, `passengers`, `routes` |
| `operations.DailyResultUnpaid` | `operations.result.events.v1` | `playerId`, `gameDay`, `amount`, `reason` |

### HTTP API (frozen)

`GET /routes`, `GET /routes/{routeId}` (plus `aircraft`), `PUT /routes/{routeId}/fares`,
`POST /routes/{routeId}/simulations` (202), `POST /audits` (202), `GET /studies/{studyId}`,
`GET /results?days=7` (1..60), all under `/api/operations`. Per-class values are
`{economy, business, first}` objects; `loadFactor` is a fraction (4 decimals). The player comes
only from the JWT; another player's route or study, and a malformed id, is 404. Additive fields
beyond the brief: `carriedLoss` on a result; `routeId`, `from`, `to` on a study.

### Coordination (ADR 0019)

Every lock site is in the ADR 0019 inventory; both jobs are in its jobs table. Lock orders:
route events take the advisory lock `operations.route_market:<routeId>` then the market row, then
(first route of a player) `operations.cursor:<playerId>` for the cursor insert; aircraft events take
`operations.aircraft:<aircraftId>` then the open segment row; settling a day holds the player's
cursor (`FOR UPDATE SKIP LOCKED`) and only inserts a result; a wallet answer locks the result (or
the study) by request id, then, for a rejection only, the cursor. No cycle: settlement never waits
for an existing result row. Exactly once per player-day comes from the cursor re-lock with a domain
re-check and the unique `(player_id, game_day)` key, not from the lease.

## Consequences

- Money moves only through the wallet, one request per player and day; replaying a day can never
  pay twice. The cash balance never goes negative: a refused loss waits on the cursor.
- Operations depends on additive upstream fields (ADR 0023). Without them it still runs: sizes
  default to 5, and an assignment without seats, cruise speed or distance opens no segment (WARN),
  so that aircraft earns nothing until it is assigned again by an upgraded Fleet.
- Results are reproducible from stored rows, so a bug fix in the formulas never rewrites history
  silently; a new formula applies to days settled after it ships.
- The network audit stays (read-only, deprecated by ADR 0023); its saga shape was reused here.

### Deferred

- Fare-change fee (needs a wallet saga per change).
- Staff and wages, loans, taxes, maintenance cost lines (the help pages' accounting).
- Stars and passenger characteristics changing demand and costs (phase 8); seasonal demand;
  competition between players on one airport pair.
- An audit's decay (only its age is shown) and a hub check on audits (Operations has no hub data).
- A "remaining demand" field per class (derivable by the client from `demandPerDay` and
  `offeredSeatsPerDay`).
