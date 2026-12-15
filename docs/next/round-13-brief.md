# Brief: round 13: cargo as its own context; the cargo research track; staff research perks

> Status: **brief, not implemented.** Frozen contract for round 13, written by the round 12 integrator
> on 2026-12-15. Three builders plus the integrator. The integrator checks the merged code against this
> file.
>
> Read first: `ARCHITECTURE.md` (sections 3, 5, 6, 7, 10, 12, 13), ADR 0018 and 0019 (outbox,
> coordination), 0026 and 0028 (research, upstream effects), 0011 and 0039 (fleet, orders), 0017, 0031 and
> 0038 (operations, characteristics, services), 0033 and 0034 (Pact, the frontend as consumer `web`), 0035
> and 0041 (staff, training and managers), and `docs/next/round-12-brief.md` (its rules still hold).
> Round 10's brief is the template for a new service (staff-service, 8092).

## Frozen numbers (read this table first)

| Item | Value |
|---|---|
| new service | **`cargo-service`**, port **8093**, schema `cargo`, Gradle `:services:cargo-service`, package `com.airlinemanager.cargo` |
| ADR cargo context (markets, rates, cargo services and characteristics, the daily cargo result) | **0044** (`0044-cargo-context.md`), cargo agent |
| ADR cargo upstream and staff research perks (research track, freighters in fleet, the passenger-demand penalty in operations, perks in staff, wallet category) | **0045** (`0045-cargo-upstream-and-staff-perks.md`), upstream agent |
| ADR frontend cargo, freighters and perks | **0046** (`0046-frontend-cargo.md`), frontend agent |
| migrations | cargo `V1__create_cargo.sql`; research `V3__cargo_track_and_staff_perks.sql`; fleet `V9__freighters.sql`; operations `V8__cargo_demand_penalty.sql`; staff `V3__research_perks.sql`; **no other** (wallet, banking, network, world, player, progression, home-view, auth) |
| new topics | **`cargo.services.events.v1`** (key `playerId`) |
| new events | `cargo.CargoServicesChanged` v1 on `cargo.services.events.v1` |
| changed events (additive, still v1) | `fleet.AircraftAssigned` gains `cargoTonnes` (integer >= 0; absent = 0); `research.ResearchCompleted` gains track `CARGO` and kinds `CARGO_SERVICE_UNLOCK`, `HIRING_DISCOUNT_PERCENT`, `TRAINING_DISCOUNT_PERCENT`, `MANAGER_COVER_BONUS` |
| new wallet reasons | `cargo.revenue` (CREDIT, CASH) and `cargo.loss` (DEBIT, CASH), both category **`cargo`** (new `CashFlowCategory.CARGO`) |
| new consumers of existing topics | cargo ← `network.route.events.v1`, `fleet.aircraft.events.v1`, `world.world.events.v1`, `research.research.events.v1`, `wallet.wallet.events.v1`; staff ← `research.research.events.v1`; operations ← `cargo.services.events.v1` (new topic) |
| new jobs | **`cargo.settlement`** (lease, `FOR UPDATE SKIP LOCKED` <= 25, at most 40 batches per run, `JobSchedules.jitteredInitialDelay`) |
| new compose variable | **`CARGO_SETTLEMENT_INTERVAL`** (default `PT30S`; CI `PT2S`), mapped to `APP_CARGO_SETTLEMENTINTERVAL`; no other |
| gateway route | `/api/cargo/**` → `cargo-service` |
| pact files | `contracts/pacts/<consumer>-<provider>.json`; frontend consumer `web` (ADR 0034); new `web-cargo-service.json` |
| branches and DONE files | `feature/cargo` → `DONE-cargo.md`; `feature/cargo-upstream` → `DONE-cargoupstream.md`; `feature/cargo-ui` → `DONE-cargoui.md` |
| READY files | `READY-cargo-pacts.md` (cargo agent), `READY-upstream-pacts.md` (upstream agent), `READY-cargo-api.md` (cargo agent), `READY-upstream-api.md` (upstream agent) |
| next free numbers after this round | ADR **0047**, port **8094**, cargo `V2`, research `V4`, fleet `V10`, operations `V9`, staff `V4`, wallet `V5`, banking `V3`, home-view `V10` |

---

## Sources (Help Center re-read on 2026-12-15)

Playrion's *Airlines Manager* Help Center (English), `https://help.airlines-manager.com/knowledge-base/<slug>/?lang=en`.
Everything here is in our own words. **No text, numbers, names or visuals are copied.** The source names ten
cargo services and two cargo characteristics: **every service name, characteristic name, number and formula
below is ours**. Every rule is marked **(source)** or **(ours)**.

**Pages that failed this time:** none. Every page below and the category index pages loaded (HTTP 200) on the
first attempt, so none needed a retry. The source has **no** article on cargo demand, cargo pricing, cargo
costs or freight scheduling: those rules are all ours.

| Page | Loaded | What we take (our words) |
|---|---|---|
| `rd-how-to-develop-the-cargo-option` | yes | A cargo research area unlocks freight-only aircraft and cargo services; a cargo service, once unlocked, is switched on in the Services page; some researches have two levels, the second a better version. No numbers. |
| `947` (cargo strategies) | yes | Cargo opens through general research, then its own research area. Cargo can be a side income on a passenger airline (unlock only services that do not cost passengers) or the whole strategy; specialised cargo services cost passenger demand; a cargo airline's routes have a higher ceiling but each aircraft earns a little less, and a tax credit offsets that. No numbers in the text. |
| `841` (adapting services) | yes | Cargo services sit in two groups (passenger services in more); every service has five settings with a neutral middle; locked settings come from research; some specialised cargo services lower passenger demand. Names and counts not used. |
| `stars-characteristics` | yes | Cargo has its own two characteristics (how fast goods arrive, how well the offer fits shippers), 0 to 1,000, separate from the passenger ones and with no effect on passengers; they come from services and research; each gives a bonus. |
| `your-aircraft` | yes | Freighters carry no passengers; cargo capacity is counted in tonnes; most passenger aircraft can also carry some freight within a shared payload (belly cargo). |
| `rd-how-to-unlock-new-aircraft` | yes | Aircraft research unlocks passenger models only; freighters come from the cargo research area. |
| `rd-what-is-the-general-research-used-for` | yes | Cargo opens at the first general level. Staff research levels ease hiring, raise the education of new hires, unlock better offices and offer senior managers further training (the list is open-ended); no numbers. |
| `iata-how-to-hire-staff` | yes | Hiring is a one-off cost far below the daily saving; the page itself says nothing about research perks. |
| `903` (services research) | yes | Each service research has two levels; nothing on cargo or staff. |
| `rd-how-does-research-work` | yes | Cargo is one of the research categories; higher levels open after enough research below; bonus research last. |
| `how-does-my-accounting-work` | yes | Structural profit = yesterday's revenue minus payroll and maintenance minus a seventh of weekly rent, loans, alliance tax and the last tax; tax in progressive brackets, weekly; a cargo bonus is added last; spreading tax is a level-4 general research. |
| `how-does-the-cash-flow-forecast-work` | yes | Columns: turnover, flight costs, studies, loans, purchases and sales, miscellaneous (tax, transfers, payroll, rewards), total; no cargo column. |

**Taxes do not exist yet and do not arrive in round 13.** The round 12 brief made the forecast's other columns
(purchases and sales, taxes, miscellaneous) conditional on taxes, so **they stay out of round 13** and move with
taxes (round 14 or later, see the end). The cargo bonus (a tax credit, **source**) waits for taxes too.

---

## Rules for all new code (acceptance criteria)

- **R1** coordination only in the database: `PESSIMISTIC_WRITE` on aggregates you change, `FOR UPDATE
  SKIP LOCKED` for work claims, advisory **xact** locks for first inserts; never `synchronized`, Java
  locks, in-memory shared state, `@Version`, session advisory locks.
- **R2** no network call inside a transaction (this round adds no synchronous remote port).
- **R3** events and wallet commands only through the outbox (`DomainEventPublisher`); never
  `KafkaTemplate` in application or web code; listeners use the existing error handler (5 attempts,
  then DLT) and the inbox; every retry bounded.
- **R4** each mini transaction does one thing; multi-lock classes document their lock order; every new
  lock site and claim gets a row in ADR 0019.
- **Job leases:** every job (and every new claim inside an existing job) takes a `JobLeases` lease, claims
  with `FOR UPDATE SKIP LOCKED` (<= 25), re-checks in the domain, releases in `finally`, registers with
  `JobSchedules.jitteredInitialDelay`; no bare `@Scheduled`.
- **Outbox-only publishing** for events and wallet commands. One aggregate per transaction (the
  ARCHITECTURE.md section 13 parent/child exception does not apply to anything in this round).
- **New service checklist:** ARCHITECTURE.md section 12, steps 1 to 11, all of them (cargo agent).
- **Frontend:** zod for every response (`z.infer`, additive fields `.optional()`), React Query with
  `<feature>Keys`, polling only through `usePollUntilSettled`, rules in plain tested functions, tests on
  `shared/testing/render.tsx`.
- **New contracts have pacts, including the frontend web pact**: every new or changed event,
  service-to-service call and frontend-to-backend endpoint ships in the same round with its consumer pact
  and its provider verification. The frontend pact tests call the **real** api functions (no local
  request helpers); the provider states are the frozen strings below. A consumer test states only what
  it reads; **one provider state per response variant a screen distinguishes** (each status value, each
  nullable block, each error code: ARCHITECTURE.md section 10); fixed examples only.
  `npm run test:pact` and `./gradlew pactConsumerTests` must leave `contracts/pacts` unchanged.
- New migrations use the frozen numbers; never edit an applied one. New events and topics go into
  ARCHITECTURE.md section 7 (catalogue, topic table, consumers).

---

# Part 1. The cargo context (cargo agent, ADR 0044)

## C-a. The context and its replicas (ours; source: cargo is a separate activity with its own research and characteristics)

- `cargo-service` owns: `CargoMarket` (one per player route: its rate history and cooldown), `CargoServices`
  (one per player: six settings and their history), `CargoDay` (one per player and game day: the day's cargo
  result and its wallet request), `cargo_cursor` (one per player: the next game day to settle).
- Replicas (insert-if-absent, then `PESSIMISTIC_WRITE`; tombstones where a row can disappear):
  - `cargo_route` ← `network.RouteOpened` / `RouteClosed` (`routeId`, `playerId`, `from`, `to`, `distanceKm`,
    `fromMarketSize`, `toMarketSize`; a missing size counts as 5 as in operations). A route's `CargoMarket` is
    created with it, unlocked or not.
  - `freighter_segment` ← `fleet.AircraftAssigned` with `cargoTonnes > 0` and `AircraftUnassigned`
    (`aircraftId`, `routeId`, `cargoTonnes`, `departures`, `roundTripMinutes`; assignment segments by time as
    operations' `flown_aircraft`). Assignments with `cargoTonnes` 0 or absent are ignored.
  - `game_clock` ← `world.GameWorldStarted`.
  - `cargo_unlock` ← `research.ResearchCompleted`: `CARGO_UNLOCKED` (the player may use cargo) and
    `CARGO_SERVICE_UNLOCK` (`ref` = `<SERVICE_ID>:PREMIUM` or `<SERVICE_ID>:BUDGET`). Unknown kinds and tracks
    are ignored.
  - wallet answers ← `wallet.WalletCredited` / `WalletDebited` / `WalletDebitRejected` for cargo's own request
    ids only (others ignored).
- Until `CARGO_UNLOCKED`, every write endpoint answers `cargo.not_unlocked` 409 and nothing is settled.

## C-b. Markets, rates and the day's cargo (all ours; source: capacity in tonnes, no other numbers)

Per route and game day `D`, per direction (the two legs are symmetric):

- `demandPerDay = (fromMarketSize + toMarketSize) × band(distanceKm)` tonnes, `band` 3 below 1,000 km, 5 from
  1,000 to 3,999 km, 7 from 4,000 km.
- `referenceRate = 60 + floor(distanceKm / 10)` CASH per tonne.
- `rate` starts at `referenceRate`. `PUT` sets it within `[ceil(referenceRate / 2), 2 × referenceRate]`,
  **from the next game day** (`cargo_rate_history(route_id, effective_from_game_day, rate)`), at most once per
  route per game day (cooldown `P1D` game time, `changeableAt`).
- Demand at the rate, in basis points: `rateFactorBp = clamp(20,000 − floor(10,000 × rate / referenceRate), 0,
  15,000)`; `demandAtRate = floor(demandPerDay × rateFactorBp / 10,000)`.
- `COVERAGE` (C-c): `demandCaptured = floor(demandAtRate × (10,000 + 2 × (COVERAGE − 500)) / 10,000)` (±10 %).
- `capacity = Σ` over the freighters flying the route on `D` of `cargoTonnes × departures that weekday`.
- `tonnes = 2 × min(demandCaptured, capacity)` (both legs).
- `revenue = floor(tonnes × rate × (10,000 + 2 × (TRANSIT − 500)) / 10,000)` (`TRANSIT` ±10 %).
- `flightCosts = Σ` per departure of `2 × (150 + floor(cargoTonnes × distanceKm / 40))`.
- `serviceCost = tonnes × max(0, Σ settings)` (each positive step costs 1 CASH per tonne carried, each
  negative step saves 1, never below 0).
- `net = Σ over routes (revenue − flightCosts − serviceCost)`.
- Cargo is **not** part of the structural profit this round (**ours**; it moves to round 14, see the end):
  stars, ranking, the rating's judgement and operations' forecast are unchanged.

## C-c. Cargo services and characteristics (source: two groups, five settings with a neutral middle, locked ends from research, specialised services cost passenger demand, two characteristics 0..1,000; names, counts and numbers ours)

| serviceId (ours) | group (ours) | characteristic | points per step | passenger demand per positive step |
|---|---|---|---|---|
| `PRIORITY_RAMP` | `HANDLING` | `TRANSIT` | 30 | 0 |
| `COLD_CHAIN` | `HANDLING` | `COVERAGE` | 25 | 0 |
| `BONDED_WAREHOUSE` | `HANDLING` | `COVERAGE` | 40 | 100 bp |
| `BROKER_NETWORK` | `COMMERCIAL` | `COVERAGE` | 30 | 0 |
| `RATE_DESK` | `COMMERCIAL` | `TRANSIT` | 25 | 0 |
| `NIGHT_FREIGHTER_SLOTS` | `COMMERCIAL` | `TRANSIT` | 40 | 100 bp |

- A domain constant (`CargoServiceCatalogue`), not a table. Settings `−2..+2`, start 0, a change applies **from
  the next game day**, at most once per service per game day (cooldown `P1D`); `+2` needs
  `CARGO_SERVICE_UNLOCK <ID>:PREMIUM`, `−2` needs `<ID>:BUDGET`; `±1` need only `CARGO_UNLOCKED`.
- `TRANSIT`, `COVERAGE` = `clamp(500 + Σ setting × pointsPerStep over that characteristic's services, 0, 1,000)`
  (**ours**: two names of our own for the source's two cargo characteristics).
- `passengerDemandPenaltyBp = 100 × (max(0, s[BONDED_WAREHOUSE]) + max(0, s[NIGHT_FREIGHTER_SLOTS]))`, 0..400.
- When an accepted change alters the penalty of the next game day, cargo publishes **`cargo.CargoServicesChanged`
  v1**: `playerId`, `passengerDemandPenaltyBp` (integer 0..400), `changedAt` (ISO instant). Nothing is published
  when the penalty does not change. The first `CargoServices` row is created under an advisory xact lock
  (`cargo.services:<playerId>`), then `PESSIMISTIC_WRITE`.

## C-d. Settlement (ours; as operations' daily settlement and staff's payroll)

- Job **`cargo.settlement`** every `app.cargo.settlement-interval` (default `PT30S`): lease, then claims
  `cargo_cursor` rows whose `next_game_day` is a complete game day `FOR UPDATE SKIP LOCKED` (<= 25, at most 40
  batches per run); per player one mini transaction settles **one** day (a player more than one day behind
  skips to yesterday: the older days get no row, **ours**, as the payroll).
- A day writes `cargo_day(player_id, game_day, tonnes, revenue, flight_costs, service_cost, net, status,
  request_id)` PK `(player_id, game_day)`: `net > 0` → `wallet.CreditRequested` `cargo.revenue`, `net < 0` →
  `wallet.DebitRequested` `cargo.loss`, both CASH, request id a UUID v5 of `cargo:<playerId>:<gameDay>`, status
  `PENDING`; `net == 0` → `SETTLED` with no command. `WalletCredited` / `WalletDebited` → `SETTLED`;
  `WalletDebitRejected` → `UNPAID` (no retry, **ours**). A cursor starts at the game day of its creation.

## C-e. HTTP API (cargo-service, player from the JWT)

| Method | Path | Result |
|---|---|---|
| `GET` | `/api/cargo` | `{ unlocked, gameDay \| null, characteristics: { TRANSIT, COVERAGE }, passengerDemandPenaltyBp, routes: [ { routeId, from, to, distanceKm, demandPerDay, referenceRate, rate, nextRate \| null, rateChangeableAt \| null, capacityPerDay, freighters } ] }` (routes by `from`, `to`) |
| `PUT` | `/api/cargo/routes/{routeId}/rate` `{ rate }` | `200` the route's row; errors `cargo.not_unlocked` 409, `cargo.route_not_found` 404, `cargo.rate_out_of_range` 400, `cargo.rate_change_cooldown` 409 (ProblemDetail carries `changeableAt`) |
| `GET` | `/api/cargo/services` | `{ services: [ { serviceId, group, characteristic, pointsPerStep, setting, nextSetting \| null, effectiveFrom \| null, changeableAt \| null, budgetUnlocked, premiumUnlocked, passengerDemandPerStepBp } ] (six, in C-c order), points: { TRANSIT, COVERAGE }, passengerDemandPenaltyBp }` |
| `PUT` | `/api/cargo/services/{serviceId}` `{ setting }` | `200` the services body; errors `cargo.not_unlocked` 409, `cargo.unknown_service` 404, `cargo.invalid_setting` 400, `cargo.setting_locked` 409, `cargo.service_change_cooldown` 409 (`changeableAt`) |
| `GET` | `/api/cargo/results?days=` | `[ { gameDay, status: "PENDING" \| "SETTLED" \| "UNPAID", tonnes, revenue, flightCosts, serviceCost, net } ]` newest first, `days` 1..14 (default 7); `cargo.invalid_days` 400 |

## C-f. Pacts of this part (cargo agent; the upstream agent owns the other side, see U-f)

| Consumer ← provider | Interactions (descriptions frozen) | Consumer test / provider method |
|---|---|---|
| cargo ← network | `network.RouteOpened v1: with market sizes`, `network.RouteOpened v1: without market sizes`, `network.RouteClosed v1` | cargo `NetworkEventsPactTest`; network's existing provider methods (same descriptions) |
| cargo ← fleet | `fleet.AircraftAssigned v1: freighter`, `fleet.AircraftUnassigned v1` | cargo `FleetEventsPactTest`; fleet `FleetMessagePactProviderTest` (upstream agent adds `: freighter`) |
| cargo ← world | `world.GameWorldStarted v1` | cargo `WorldEventsPactTest`; existing provider method |
| cargo ← research | `research.ResearchCompleted v1: cargo unlocked`, `research.ResearchCompleted v1: cargo service unlock` | cargo `ResearchEventsPactTest`; research `ResearchMessagePactProviderTest` (upstream agent) |
| cargo ← wallet | `wallet.WalletCredited v1`, `wallet.WalletDebited v1`, `wallet.WalletDebitRejected v1` | cargo `WalletEventsPactTest`; existing provider methods |
| wallet ← cargo | `wallet.CreditRequested v1: cargo.revenue in CASH`, `wallet.DebitRequested v1: cargo.loss in CASH` | wallet `CargoCommandsPactTest` (upstream agent); cargo `CargoMessagePactProviderTest` (this agent) |
| operations ← cargo | `cargo.CargoServicesChanged v1` | operations `CargoEventsPactTest` (upstream agent); cargo `CargoMessagePactProviderTest` (this agent) |
| web ← cargo | provider states in cargo's `WebHttpPactProviderTest` (below) | interactions: frontend agent |

Web provider states (frozen; `"player 11111111-2222-4333-8444-555555555555 is logged in and …"`):

- `"… and has not unlocked cargo"`: `GET /api/cargo` (`unlocked` false, one route), `PUT …/rate` and `PUT
  /api/cargo/services/{id}` → 409 `cargo.not_unlocked`.
- `"… and has cargo on route DXB-LHR"`: `GET /api/cargo` (unlocked, one route, one freighter, `nextRate` null),
  `PUT …/rate` 200, `cargo.rate_out_of_range` 400, `cargo.route_not_found` 404 (another route id), `GET
  /api/cargo/services` (all 0, `nextSetting` null), `PUT` service 200, `cargo.unknown_service` 404,
  `cargo.invalid_setting` 400, `cargo.setting_locked` 409 (`+2` without research), `GET /results?days=0` →
  `cargo.invalid_days` 400.
- `"… and changed the cargo rate of DXB-LHR today"`: `GET /api/cargo` with `nextRate` and `rateChangeableAt`
  non-null; `PUT …/rate` → 409 `cargo.rate_change_cooldown`.
- `"… and changed PRIORITY_RAMP today"`: `GET /api/cargo/services` with `nextSetting`, `effectiveFrom`,
  `changeableAt` non-null; `PUT` → 409 `cargo.service_change_cooldown`.
- `"… and has a specialised cargo service"`: `GET /api/cargo` and `GET /api/cargo/services` with
  `passengerDemandPenaltyBp` 100.
- `"… and has a settled cargo day"`, `"… and has an unpaid cargo day"`, `"… and has a cargo day being paid"`:
  `GET /results` with one row `SETTLED`, `UNPAID`, `PENDING`.
- `"… and has no game day yet"`: `GET /api/cargo` with `gameDay` null; `GET /results` empty.

---

# Part 2. Cargo upstream (upstream agent, ADR 0045)

## U-a. Research `V3`: the cargo track (source: a cargo research area after the general cargo option; costs ours)

- New track **`CARGO`**; its items reuse the existing item kinds `AIRCRAFT` (freighters) and `SERVICE` (cargo
  services) with their existing `countsForLevel`, so no new kind is needed for them. All sit on track level 1
  and each requires `GEN-CARGO-1` (`research_prerequisite`):

| researchId | effects | cost R$ | duration s | also requires |
|---|---|---|---|---|
| `CRG-KF-20` | `AIRCRAFT_UNLOCK` `KF-20` | 500,000 | 600 | – |
| `CRG-AF-60` | `AIRCRAFT_UNLOCK` `AF-60` | 1,500,000 | 1,800 | `CRG-KF-20` |
| `CRG-AF-120` | `AIRCRAFT_UNLOCK` `AF-120` | 4,000,000 | 3,600 | `CRG-AF-60` |
| `CRG-SVC-<SERVICE_ID>` (six, one per C-c service) | `CARGO_SERVICE_UNLOCK` `<SERVICE_ID>:BUDGET` **and** `<SERVICE_ID>:PREMIUM` | 600,000 | 900 | – |

- Widen `research_item.research_id` (and its CHECKs) in `V3` if `CRG-SVC-NIGHT_FREIGHTER_SLOTS` does not fit.

## U-b. Research `V3`: staff perks (source: staff research eases hiring, better-educated hires, offices, senior-manager training, no numbers; the three effects and numbers ours)

| researchId | general level | effect (value = the player's new total) | cost R$ | duration s | requires |
|---|---|---|---|---|---|
| `GEN-STAFF-1` | 1 | `HIRING_DISCOUNT_PERCENT` 20 | 500,000 | 600 | – |
| `GEN-STAFF-2` | 2 | `TRAINING_DISCOUNT_PERCENT` 25 | 1,500,000 | 1,800 | `GEN-STAFF-1` |
| `GEN-STAFF-3` | 3 | `MANAGER_COVER_BONUS` 10 | 4,000,000 | 3,600 | `GEN-STAFF-2` |

- New item kind `STAFF` with `countsForLevel` false (as `FLEET`), so the general levels open as before.
- All new kinds and the `CARGO` track are additive in `ResearchCompleted` v1; consumers ignore what they do not
  read; totals: the larger wins, an older `completedAt` is ignored.

## U-c. Fleet `V9`: freighters (source: freighters carry no passengers, capacity in tonnes, unlocked by cargo research; models and numbers ours)

- `aircraft_model` and `aircraft` gain `cargo_tonnes INT NOT NULL DEFAULT 0`; the `cabin_units > 0` CHECKs become
  `cabin_units >= 0` with `CHECK ((cabin_units > 0) <> (cargo_tonnes > 0))` (an aircraft is a passenger
  aircraft or a freighter, never both). Three gated models (`unlock_research_id` = the U-a ids):

| modelId | name | maker | range km | cruise km/h | category | cargo t | price | check A | check D |
|---|---|---|---|---|---|---|---|---|---|
| `KF-20` | Kestrel 20F | Kestrel Aerospace | 2,200 | 560 | 3 | 20 | 1,500,000 | 22,000 | 150,000 |
| `AF-60` | Aerolis Hauler 60 | Aerolis | 5,200 | 800 | 6 | 60 | 4,800,000 | 70,000 | 480,000 |
| `AF-120` | Aerolis Hauler 120 | Aerolis | 8,500 | 850 | 8 | 120 | 11,000,000 | 160,000 | 1,100,000 |

- A freighter is bought, ordered (round 11 orders included), scheduled, checked and sold like any aircraft, with
  economy, business and first all 0 (anything else `fleet.invalid_cabin` 400). `fleet.AircraftAssigned` gains
  `cargoTonnes` (0 for passenger aircraft). `GET /api/fleet/models`, `/models/{id}` and `/aircraft…` gain
  additive `cargoTonnes`. Staff's job rule is unchanged (a freighter brings `3 + ceil(0 / 30)` = 3 jobs).

## U-d. Operations `V8`: freighters ignored, the passenger-demand penalty (source: specialised cargo services cost passenger demand; the size ours)

- The fleet listener ignores `AircraftAssigned` with `cargoTonnes > 0` (and the matching unassign is a no-op):
  freighters never fly passengers or cost operations anything.
- `V8`: `cargo_demand_penalty_history(player_id, effective_from_game_day, penalty_bp, changed_at)` PK `(player_id,
  effective_from_game_day)`, written by a new `CargoEventsListener` (inbox, DLT) from `cargo.CargoServicesChanged`
  with `effective_from_game_day` = the game day of `changedAt` + 1, newer `changedAt` wins (insert-if-absent then
  `PESSIMISTIC_WRITE`; ADR 0019 row), exactly as the training points of round 12.
- The settlement of day `D` (and the forecast's `ESTIMATE` as far as known) multiplies each route line's
  passenger demand by `(10,000 − penaltyBp(D)) / 10,000`, floored, before fares and capacity; `penaltyBp(D)` is the
  newest row with `effective_from_game_day <= D`, else 0. No API change in operations.

## U-e. Staff `V3`: research perks (ours, from U-b)

- `V3`: `research_perk(player_id PK, hiring_discount_percent, training_discount_percent, manager_cover_bonus,
  updated_at)`; a new listener of `research.research.events.v1` (consumer group `staff-service`, inbox, DLT)
  stores the three totals (larger wins, older `completedAt` ignored) in one mini transaction, then, **in a second
  mini transaction**, recomputes the workforce under its `PESSIMISTIC_WRITE` (the cover changes the payroll;
  `WorkforceChanged` only when the payroll changed). Lock order in ADR 0019.
- Hiring cost per worker `= hiringCost − floor(hiringCost × h / 100)`; training cost per worker and step `= cost −
  floor(cost × t / 100)`; both fixed when the request is made (a pending request keeps its cost). Cover per
  manager `= 40 + bonus` in `covered` and `overRatio` (T-e of round 12).
- `GET /api/staff` gains additive `perks: { hiringDiscountPercent, trainingDiscountPercent, managerCoverBonus }`;
  `wages.hiringCost`, `wages.trainingCost` and `managers.coverPerManager` become the player's effective values
  (unchanged for a player without perks).

## U-f. Wallet: the `cargo` category

- `CashFlowCategory.CARGO("cargo")` for `cargo.revenue` and `cargo.loss`, with its test. No migration.

## U-g. Pacts of this part (upstream agent)

| Consumer ← provider | Interactions (descriptions frozen) | Consumer test / provider method |
|---|---|---|
| operations ← cargo | `cargo.CargoServicesChanged v1` | operations `CargoEventsPactTest` (this agent); provider: cargo agent |
| operations ← fleet | `fleet.AircraftAssigned v1: freighter` (ignored) | operations' existing `FleetEventsPactTest`; fleet `FleetMessagePactProviderTest` (this agent) |
| wallet ← cargo | `wallet.CreditRequested v1: cargo.revenue in CASH`, `wallet.DebitRequested v1: cargo.loss in CASH` | wallet `CargoCommandsPactTest` (this agent); provider: cargo agent |
| staff ← research | `research.ResearchCompleted v1: staff perks` | staff `ResearchEventsPactTest` (this agent); research `ResearchMessagePactProviderTest` (this agent) |
| cargo ← research, cargo ← fleet | the C-f descriptions | provider methods in research and fleet (this agent) |
| web ← fleet | `"… and sees a freighter in the catalogue"` (models with a freighter: `cargoTonnes` > 0, `cabinUnits` 0), `"… and has a freighter in service on route DXB-LHR"` (aircraft list and detail with `cargoTonnes`) | fleet `WebHttpPactProviderTest` |
| web ← staff | `"… and has staff research perks"` (`perks` non-null, discounted `wages.hiringCost` and `trainingCost`, `coverPerManager` 50) | staff `WebHttpPactProviderTest` |
| web ← research | `"… and sees the cargo track"` (the tree with `CARGO` items, one startable) | research `WebHttpPactProviderTest` |
| web ← wallet | `"… and has cargo income"` (summary with a `cargo` category) | wallet `WebHttpPactProviderTest` |

---

# Part 3. Frontend (frontend agent, ADR 0046)

- **`/cargo`** (new route, `paths.cargo`, dock link "Cargo"): locked state with a link to `/research` while
  `unlocked` is false; the two characteristics; the passenger-demand penalty as a warning when > 0; the routes
  table (demand, reference rate, rate, the next rate, capacity, freighters) with a rate editor (range and
  cooldown, a demand-at-rate preview by a plain tested function mirroring C-b); the six services in two groups
  as on `/services` (settings −2..+2, locks, cooldown, the penalty per step shown on the two specialised ones);
  the results table (7 days, the three statuses in words). Keys `cargoKeys` (`overview`, `services`,
  `results`), `cargoMutations`; a change invalidates the overview, the services and the characteristics.
  No polling (reads refetch on focus).
- **Fleet:** freighters in the catalogue with their tonnes and the cargo track's lock; the buy and order forms
  hide the cabin for a freighter and send zeros; the aircraft list and detail show tonnes.
- **Research:** the `CARGO` track shown as its own group; the `STAFF` items in the general track.
- **Staff:** a perks line (the three values) when `perks` is present; the cost preview uses the effective costs.
- **Cash flow / Home:** the `cargo` category has a label.
- **Web pacts (this agent):** a new `cargoApi.pact.test.ts` (every C-e interaction, one per frozen state and
  code) and new interactions in `fleetApi`, `staffApi`, `researchApi` and `walletApi` pact tests on the U-g
  states, all calling the real api functions; `npm run test:pact` regenerates the `web-*.json` files, committed.

---

## Ownership (disjoint)

| Agent | Branch | Owns |
|---|---|---|
| **Cargo agent** | `feature/cargo` | `services/cargo-service/**` (new); the wiring of section 12 step 8: `settings.gradle.kts`, the root `build.gradle.kts` `serviceModules`, `docker-compose.yml` (the service, the gateway's `depends_on`, `CARGO_SETTLEMENT_INTERVAL`), the gateway (`GatewayProperties`, `WebClientConfig`, `ProxyController`, `ProxyControllerTest`, its three ymls), `.github/workflows/ci.yml` (**image matrix only**), `scripts/local/start-all.ps1`, `status.ps1`, `.env.example`, the README port table, service tree and schema list; ADR 0044; ARCHITECTURE.md section 3 (cargo row, context map, glossary: Cargo market, Cargo rate, Cargo service, Freighter, Cargo day, `TRANSIT`, `COVERAGE`) and section 7 (topic, event, cargo's consumer rows); ADR 0019 rows; `docs/decisions/agent-cargo.md`, `READY-cargo-pacts.md`, `READY-cargo-api.md`, `DONE-cargo.md`. |
| **Upstream agent** | `feature/cargo-upstream` | in `services/research-service/`: `V3` and the new kinds and track; in `services/fleet-service/`: `V9`, freighters, `cargoTonnes`; in `services/operations-service/`: `V8`, the penalty replica and `CargoEventsListener`, the freighter filter, the demand factor; in `services/staff-service/`: `V3`, perks, the research listener; in `services/wallet-service/`: `CashFlowCategory` and `CargoCommandsPactTest`; the U-g consumer tests and provider methods and the four web states; ADR 0045; ARCHITECTURE.md section 3 (research, fleet, operations, staff rows) and section 7 (the changed events, the new consumer rows of operations and staff); ADR 0019 rows; `docs/decisions/agent-cargoupstream.md`, `READY-upstream-pacts.md`, `READY-upstream-api.md`, `DONE-cargoupstream.md`. |
| **Frontend agent** | `feature/cargo-ui` | `frontend/web/**` (including the `*.pact.test.ts` files and the regenerated `contracts/pacts/web-*.json`), ADR 0046, ARCHITECTURE.md section 6 frontend tree; `docs/decisions/agent-cargoui.md`, `DONE-cargoui.md`. |

**Shared files** (keep both sides on merge): `ARCHITECTURE.md` sections 3 and 7, ADR 0019 tables,
`docs/next/feature-inventory.md` (rows 36 and 37 only), `contracts/pacts` (each file has one writer: the consumer).

**Order (the READY files).**
1. Each backend agent first writes its **consumer** pact tests (they need no code of the other side), runs
   `./gradlew :services:<svc>:pactConsumerTests`, commits the files and writes its `READY-*-pacts.md` (the
   descriptions and the payload examples). The cargo agent's are cargo ← network, fleet, world, research,
   wallet; the upstream agent's are operations ← cargo, operations ← fleet, wallet ← cargo, staff ← research.
2. Each backend agent merges the other's branch **once** the other's `READY-*-pacts.md` exists, and writes its
   provider methods against those files (the cargo agent: wallet ← cargo, operations ← cargo; the upstream
   agent: cargo ← fleet, cargo ← research, staff ← research).
3. Each backend agent writes its `READY-*-api.md` after its endpoints and web states. The frontend agent builds
   against the frozen tables from `main` and merges both backend branches when both `READY-*-api.md` files
   exist, to run `npm run test:pact` and commit the `web-*.json` files.
4. The integrator merges `feature/cargo-upstream`, then `feature/cargo`, then `feature/cargo-ui`, and runs
   nothing. Expected conflicts: ARCHITECTURE.md sections 3 and 7, ADR 0019 tables, the inventory rows.

Each agent writes `docs/decisions/agent-<name>.md` and `DONE-<name>.md` with a "not verified locally" list.

## Tests CI must run

- **Pact:** `./gradlew pactConsumerTests` and `npm run test:pact` leave `contracts/pacts` unchanged; every new
  message interaction (C-f, U-g) and every new web interaction verified in `./gradlew build`.
- **Domain (cargo):** demand bands at 999 / 1,000 / 3,999 / 4,000 km and a missing market size; the rate range
  edges and the factor at `ref / 2`, `ref`, `2 × ref`; `COVERAGE` and `TRANSIT` at 0, 500, 1,000; capacity per
  weekday; tonnes capped by demand and by capacity; costs; `serviceCost` floored at 0; the catalogue; locks per
  end; the penalty 0..400; the event only on a change.
- **Domain (upstream):** freighter CHECK and cabin refusal; operations ignores freighters; the penalty factor and
  its effective day; hiring and training discounts floored; cover 40 + bonus at the ratio edge; the research
  rows and prerequisites.
- **Application with fakes:** a cargo day credited, debited, rejected (`UNPAID`), zero; one day per run; the
  cursor skipping to yesterday; a rate and a setting from the next game day with their cooldowns; replicas
  idempotent; the perks applied in two mini transactions with `WorkforceChanged` once.
- **Testcontainers:** cargo `V1` and its settlement job with two runners settling each day once; research `V3`,
  fleet `V9` on existing rows (passenger aircraft keep `cargo_tonnes` 0), operations `V8`, staff `V3`.
- **ArchUnit:** the three rule classes in cargo (new) and green in research, fleet, operations, staff, wallet.
- **Frontend:** schema tests, `/cargo` (locked, rates, services, results), the demand preview function, the
  freighter in fleet forms, the cargo track, the perks line.
- **e2e (integrator extends):** a fourth, fresh player: free hub at DXB, a route DXB-LHR, `GET /api/cargo` →
  `unlocked` false and `PUT` rate → 409 `cargo.not_unlocked`; research `GEN-CARGO-1` then `CRG-KF-20` with the R$
  budget (CI's `RESEARCH_DURATION_DIVISOR`; raise the wait as round 8 did); `unlocked` true; buy a `KF-20` with
  zero seats → IN_DELIVERY then delivered; assign it to DXB-LHR daily; set the rate to the reference rate + 10;
  a `SETTLED` cargo day with `tonnes > 0` and a `cargo.revenue` movement in the `cargo` category (CI sets
  `CARGO_SETTLEMENT_INTERVAL=PT2S`); `BONDED_WAREHOUSE` +1 → `passengerDemandPenaltyBp` 100 in
  `GET /api/cargo/services`; `+2` → 409 `cargo.setting_locked`. Then `GEN-STAFF-1` → `perks.hiringDiscountPercent
  == 20` and `wages.hiringCost == 240` in `GET /api/staff`.

## Size and fallback

Round 13 is the size of round 10 (a new service and its upstream). If the upstream agent runs long, **Part 2
U-b, U-e and the staff web state (staff research perks) move to round 14 as a whole**: nothing in cargo depends
on them. Nothing else may be dropped.

## Round 14 and later (not in round 13)

- **Round 14:** cargo in the structural profit (a `cargo.CargoDaySettled` event read by operations or by
  progression and banking, so stars, ranking and the rating's judgement count cargo; **ours**, deferred to keep
  round 13 to one new context); cargo on Home; belly cargo on passenger aircraft (a shared payload, **source**);
  cargo bonus research (characteristic points straight into `TRANSIT` / `COVERAGE`, **source**: bonus
  researches); staff jobs by freighter tonnes.
- **With taxes (round 14 or later, its own brief):** weekly taxes in brackets and rent in the structural profit
  (**source**), the cargo bonus as a tax credit (**source**), the forecast's purchases and sales, taxes and
  miscellaneous columns (**source**: the cash-flow forecast's columns), and spreading tax as a level-4 general
  research (**source**).
- **Later:** the airline value (43), `SAFETY` bonuses (44), the Lab bonus currency (39, not planned).

## Out of scope

Cargo in the structural profit, stars, ranking or the rating; belly cargo; cargo on Home; taxes, rent and
alliance tax; the forecast's other columns; cargo bonus research; a Pact Broker; any service other than
`cargo-service`.
