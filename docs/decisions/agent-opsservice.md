# Decision log: Agent 1, operations-service (round 7)

Branch `feature/operations-service`. Contract: `docs/next/round-7-brief.md` (frozen), section B.
Standing rule for this round: no questions to the user; every open point is decided here, taking
the recommended option. ADR 0017 is the durable record; this log keeps the reasoning.

## 1. Plan

### Language (ARCHITECTURE.md section 3)

Market size, Route market, Demand (weekly, each way, per class; per day = weekly / 7), Fare,
Reference fare, Offered seats, Load factor, Flown aircraft (segment), Game day, Daily result,
Carried loss, Settlement, Market study (Audit, Simulation).

### Aggregates and rows

| Thing | Kind | Table(s) | Changed by |
|---|---|---|---|
| `RouteMarket` | aggregate, id `routeId` | `route_market`, child `fares_history` | `RouteOpened`, `RouteClosed`, `PUT …/fares` |
| `DailyResult` | aggregate, id `(playerId, gameDay)` (row PK `result_id`, unique `(player_id, game_day)`) | `daily_result`, child `route_day_line` | settlement job, wallet answers |
| `MarketStudy` | aggregate, id `studyId` | `market_study` | `POST …/simulations`, `POST /audits`, wallet answers, timeout job |
| flown aircraft | replica (not an aggregate) | `flown_aircraft` (one row per assignment segment) | `AircraftAssigned`, `AircraftUnassigned` |
| settlement cursor | job work row (not an aggregate) | `settlement_cursor(player_id PK, last_settled_game_day, carried_loss)` | first `RouteOpened`, settlement job, `WalletDebitRejected` |
| game clock | cache | `game_clock` (one row) | `GameWorldStarted` |

### Lock order per use case (R4)

| Use case | Locks, in order |
|---|---|
| `RouteOpened` | advisory xact `operations.route_market:<routeId>` → (new) market row; then advisory xact `operations.cursor:<playerId>` → cursor insert if absent |
| `RouteClosed` | advisory xact `operations.route_market:<routeId>` → market row `PESSIMISTIC_WRITE` (or tombstone insert) |
| change fares | market row `PESSIMISTIC_WRITE` |
| `AircraftAssigned` / `AircraftUnassigned` | advisory xact `operations.aircraft:<aircraftId>` (the aircraft's lock: the open segment may not exist yet) → open segment row `PESSIMISTIC_WRITE`; partial unique index `ux_flown_aircraft_open` backstop |
| `GameWorldStarted` | advisory xact `operations.game_clock:main` |
| settlement claim | `settlement_cursor` `FOR UPDATE SKIP LOCKED LIMIT 25` (short claim transaction, returns ids) |
| settle one player-day | cursor row `FOR UPDATE SKIP LOCKED` (held elsewhere → skip) → insert `daily_result` (unique `(player_id, game_day)` backstop); market and segment reads are plain reads |
| wallet answer to a day | `daily_result` row by `request_id` `PESSIMISTIC_WRITE` → (rejection only) cursor row `PESSIMISTIC_WRITE` |
| wallet answer to a study | `market_study` row by `debit_request_id` `PESSIMISTIC_WRITE`; plain reads of market and segments |
| study request | none (new row; random ids) |
| study timeout job | `market_study` `FOR UPDATE SKIP LOCKED LIMIT 25` |

No cycle: settlement never locks an existing `daily_result` row; the wallet answer never waits for a
cursor while a settlement of the same player waits for it (settlement holds the cursor, then only
inserts a new result row of another day).

### Lock sites for the ADR 0019 inventory

`RouteMarketPersistenceAdapter.lockForReplication`, `RouteMarketSpringDataRepository.findByIdForUpdate`,
`FlownAircraftPersistenceAdapter.lockAircraft` + `findOpenForUpdate`, `SettlementCursorPersistenceAdapter.lockForCreation`,
`claimDueSkipLocked`, `findForUpdateSkipLocked`, `findForUpdate`, `DailyResultSpringDataRepository.findByRequestIdForUpdate`,
`MarketStudySpringDataRepository.findByDebitRequestIdForUpdate`, `findOverdueForUpdateSkipLocked`,
`GameClockPersistenceAdapter.lockForProjection`, `JobLeases.tryAcquire("operations.settlement" | "operations.study-timeout")`.

## 2. Decisions (recommended option taken each time)

1. **Departure → game day.** Game time is UTC (`gameEpoch + (now − startedAt) × speed`). A game
   day is the UTC `LocalDate` of game time; its weekday index is `dayOfWeek − 1` (Monday 0). A
   departure at minute `m` flies on the day whose index is `m / 1440`, at `dayStart + (m mod 1440)`
   minutes. A segment counts the departure when that instant lies in `[from_game, to_game)`. So a
   reschedule mid-day (Unassigned then Assigned, 1 µs apart) counts each departure once: the old
   week before the change, the new week after it. The brief's "pro rata" of the background brief is
   replaced by this exact rule (the round 7 brief already says "who was assigned with which
   departures during that day").
2. **Segment times.** `from_game` / `to_game` are game instants computed from the event's
   `occurredAt` with the cached game clock when the event is handled, and stored. A later
   `GameWorldStarted` does not rewrite history (reproducible). Without a cached clock the clock is
   "not started" (game time stands at 1970-01-01), so a segment opened then counts from the start
   of time; harmless, it only widens the window.
3. **Missing upstream fields.** Missing `fromMarketSize` / `toMarketSize` = 5 (brief). Missing
   seats, `cruiseKmh` or `distanceKm` on `AircraftAssigned`: the segment is not opened, WARN
   (brief); an open segment of that aircraft is still closed. `cabinUnits` is not on the frozen
   event list, so it is derived as `economy + 2 × business + 3 × first` (the cabin rule of ADR
   0011); an optional `cabinUnits` field is used when present.
4. **Integer passengers.** Daily demand per class = `floor(base × (2 × ref − p) / (7 × ref))`
   (exact integer arithmetic). Carried = `min(daily demand, offered seats)`, whole passengers, so
   revenue `2 × carried × fare` is whole and "rounded down" holds by construction.
5. **Reference fares.** `economy = round_half_up(40 + 0.09 × km)`; `business = round_half_up(2.6 ×
   economy)` and `first = round_half_up(4.5 × economy)` from the rounded economy fare, so the three
   fares the player sees keep the stated ratios.
6. **Costs.** Per aircraft and day: `30 × cabinUnits × 2 × deps × km / cruise` + `500 × deps`;
   per route: `+ 6 × passengers` (both legs, `passengers = 2 × Σ carried`). Summed exactly
   (`BigDecimal`, scale 6 for the one division) and rounded half down once per route line. Totals
   are sums of the lines. `DailyResultSettled.passengers` = Σ line passengers (both legs).
7. **Carried loss lives on the cursor.** `settlement_cursor.carried_loss` is the unpaid loss not yet
   taken into a result. Settling day `D` takes it as `carriedLoss` and resets it to 0;
   `WalletDebitRejected` for day `D` sets the result `UNPAID` and adds `−n` to the cursor in the
   same transaction (lock order: result, then cursor). This works whatever order answers and later
   days arrive in (a catch-up settles several days before any answer). The cursor is the job's work
   row, not an aggregate, so "one aggregate per transaction" holds.
8. **Empty days are recorded.** A complete game day with no flights and no carried loss still gets
   a `DailyResult` (all zero, `SETTLED`, `DailyResultSettled` with zeros): the history has no gaps
   and Home always shows the last day.
9. **requestId.** RFC 4122 v5 (SHA-1) over the name `operations:<playerId>:<gameDay ISO>` in a fixed
   namespace UUID `6f0e5b0c-6d1b-5d8e-9a51-0b7a3c2e4d10` (ours, constant forever).
10. **Catch-up.** `lastComplete = today − 1`. If more than 7 days are due, the older ones are
    skipped (cursor moved to `lastComplete − 7`, one WARN with the range), then up to 7 days are
    settled oldest first, one mini transaction each. The first cursor row is
    `last_settled_game_day = opening day − 1`.
11. **Claim shape.** The claim transaction selects due cursors `FOR UPDATE SKIP LOCKED LIMIT 25`
    ordered by `player_id` after the last id of the run (keyset), commits, and each player-day then
    re-locks its cursor `FOR UPDATE SKIP LOCKED` and re-checks `last_settled_game_day = D − 1` in
    the domain. A second instance either skips the row or finds it already advanced; the unique key
    is the backstop (exactly once).
12. **Fares history.** `fares_history(route_id, effective_from_game_day)` PK. Opening writes the
    reference fares effective from the opening day; a change at game day `D` writes `D + 1`
    (replacing a row for `D + 1` if the cooldown was configured shorter than a day). A day uses the
    row with the greatest `effective_from ≤ D` (or the earliest row for older days).
13. **Cooldown** is game time (`app.operations.fare-change-cooldown`, default `P1D`) from
    `faresChangedAt`; `faresChangeableAt` in the API = `faresChangedAt + cooldown`, or the market's
    opening game instant when never changed. Changing to the same fares is a no-op (no event, no
    cooldown).
14. **API shapes** (the brief lists fields, not nesting): `fares`, `referenceFares`, `demandPerDay`,
    `offeredSeatsPerDay` and `loadFactor` are each `{economy, business, first}` objects, as `fares`;
    `estimatedDailyProfit` is one number per route (costs are per aircraft, not per class);
    `faresChangeableAt` an ISO-8601 game instant. Estimates are the 7 weekdays with the current
    supply (open segments) and fares, averaged: `offeredSeatsPerDay = floor(weekly / 7)`,
    `loadFactor = weekly carried / weekly offered` (4 decimals, 0 when nothing offered),
    `estimatedDailyProfit = floorDiv(weekly profit, 7)`. `demandPerDay` is the daily demand at the
    current fare.
15. **Studies.** `POST /routes/{id}/simulations` validates the fares against the bounds (400) and the
    route (404 / 409 closed) before charging. `POST /audits {from, to}` needs airport data: World over
    HTTP through a `@RemoteCall` port `AirportCatalogue` (World's `AirportResponse`, `marketSize`
    missing = 5, `trafficStars` for the fee), called before the transaction with the caller's
    token, run-time guard `NoTransactionGuard` (R2; the brief allows it). No hub check (Operations
    has no hub data; the fee is the same). Result computed when paid; `gameDay` = game day of
    completion; `ageGameDays = today − gameDay`; both null until `COMPLETED`. Audit result per class:
    `idealFare` (= reference fare), `weeklyDemand` and `demandPerDay` at it, `weeklyTurnover =
    2 × weeklyDemand × idealFare` (both directions, all demand carried). Simulation result: the
    market view at the simulated fares.
16. **Payment timeout** of a study: `app.operations.studies.payment-timeout` 10 min real time, job
    every 15 s (`app.operations.study-timeout-interval`). Late debit → `study.refund` credit, once.
17. **Wallet answers.** `WalletCredited` (`flight.revenue`) and `WalletDebited` (`flight.loss` or
    `route.study`) and `WalletDebitRejected` are read; matched by `requestId` and player; a credit
    answer to a debit request (or the reverse) changes nothing (`NO_CHANGE`, logged at INFO);
    unknown ids are ignored silently (other askers share the topic).
18. **Kafka listener ids.** One `@KafkaListener` per topic, group `operations-service`, DLT
    `<topic>.operations-service.dlt` declared for each consumed topic.
19. **Results endpoint.** `days` 1..60, default 7 (outside → 400 `request.invalid`).
20. **Market tombstone.** `RouteClosed` for an unseen route stores a `CLOSED` market without
    airports (sizes 5, distance 0); a later `RouteOpened` of it is ignored (as fleet and home-view).
21. **Settlement job loop.** Per run: claim ≤ 25 due players (keyset), and per claimed player run
    mini transactions until nothing more is due, at most `catch-up + 1` (8) steps (one skip, then
    the kept days); at most 40 claims (1,000 players) per run, the next run continues. A failure of
    one player is logged and the run goes on with the next.
22. **Rescheduling** is `AircraftUnassigned` then `AircraftAssigned` (round 6); an
    `AircraftAssigned` while a segment is open also closes it first (same instant), so a lost or
    reordered unassign cannot leave two open segments.
23. **Malformed ids** in paths (`routeId`, `studyId`) answer 404 with the not-found code (they
    cannot name a resource), not 400.
24. **Additive response fields** beyond the frozen lists: `carriedLoss` on each result; `routeId`,
    `from`, `to` on a study. Allowed by the versioning rules (additive).
25. **Audit of one airport to itself** is refused before calling World (400 `operations.same_airport`).
    An airport World does not know is 404 `operations.airport_not_found`; World down or an answer
    without position or traffic stars is 503 `operations.airports_unavailable`.
26. **Fare 0 or below** in a request is `operations.fare_out_of_range` (400), like any out-of-bounds
    fare; a missing field is 400 `request.invalid`.
27. **e2e smoke not extended here.** The brief's extended smoke needs Fleet's round 7 fields
    (Agent 2) and a fast world speed in the e2e environment; it is left to the integration step
    after both branches merge (recorded in DONE-opsservice.md).
28. **Hibernate mapping.** `flown_aircraft.departures` is `int[]` with `@JdbcTypeCode(SqlTypes.ARRAY)`;
    `market_study.result` is `jsonb` written by the persistence adapter with the application's
    `ObjectMapper` (the domain result records round-trip, unit-tested). Both are checked by
    `ddl-auto: validate` only in the Testcontainers tests (CI).
