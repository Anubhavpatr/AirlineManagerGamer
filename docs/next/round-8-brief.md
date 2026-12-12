# Brief: round 8 (phase 8): stars, passenger characteristics, the spending level, ranking

> Status: **brief, not implemented.** This is the frozen contract for round 8, and the integrator
> checks the merged code against it. It replaces `docs/next/progression-brief.md` where the two
> differ. That file was written before rounds 5 to 7: keep it as background. Read
> `ARCHITECTURE.md` (sections 3, 5, 6, 7, 12, 13) first, then these ADRs:
> - ADR 0017 (operations) and ADR 0023 (operations upstream and Home);
> - ADR 0018 (outbox relay) and ADR 0019 (database coordination);
> - ADR 0024 (frontend operations) and ADR 0025 (wallet cash flow).
>
> Then read `docs/next/round-7-brief.md`.
>
> ADR numbers (the next free ones after 0025):
> - **0026**: Agent 1, progression context;
> - **0027**: Agent 2, spending level, characteristics and bonuses in Operations, plus Home;
> - **0028**: Agent 3, frontend.

## Why

From round 7 on, every game day settles a result. Nothing yet says how well an airline is doing over
time or against other players. Nothing rewards one way of flying over another either. Round 8 adds
four things:
- it turns the daily result into **stars** and a **ranking**;
- it adds **passenger characteristics**, which follow from how the player flies and change demand;
- it adds the **spending level**, a player setting that trades costs against service;
- it shows these on Home and on two new screens.

Out of this round: the agenda (objectives), the airline name and public profile, and airline value
(see "Out of scope").

## Sources

These Help Center pages are from Playrion's *Airlines Manager*, in English. They were read in depth
for this brief on 2026-12-13. Everything below is in our own words. We copy no text, numbers, names
or visuals, and every number in this brief is our own. The working URL form was
`https://help.airlines-manager.com/knowledge-base/<slug>/?lang=en`. The form
`/en/knowledge-base/<slug>` answered HTTP 404 for every page, also when retried through the category
links.

| Page | Loaded? | What we took from it (our words) |
|---|---|---|
| `knowledge-base/stars-characteristics` | yes | Stars stand for the airline's reputation. They follow the 7-day average of the structural profit, and stars already earned are lost when that average falls. Passenger characteristics reflect what passengers think. Each one is valued by a kind of route or a class, and each gives a bonus: entertainment matters on long and medium routes, low prices on short and medium routes, punctuality for economy and business, safety for business and first. Comfort lets a luxury airline charge more. Extra on-board income suits low-cost airlines. An "expenses" scale lowers or raises per-flight costs. The scales are 0 to 1000, and the expenses scale is centred on zero. The values come from services, research and objectives. The page gives no star count, no thresholds, no tier names and no bonus sizes. |
| `knowledge-base/general-ranking` | yes | The ranking orders players by the same 7-day average and is refreshed once a day at midnight. Its columns are position, airline name, airline value, the average and the stars. It can be filtered by three star tiers, but the page gives no tier bounds. No formula. |
| `knowledge-base/information-boards` | yes | Home shows the previous day's finances, the ranking position over the last 7 days and the results over the last 7 days. Paid extras are not used. |
| `knowledge-base/how-does-my-accounting-work` | yes | The structural profit is the previous day's income minus that day's running charges and a seventh of each weekly charge. Its 7-day average drives stars and ranking. The worked example's figures are not used. |
| `knowledge-base/web-how-does-ams-airline-network-work` | yes | Per-flight "other costs" grow with the expenses setting and with passengers carried (empty seats cost). Wear, flight length and aircraft price affect them too. No formula. |
| a separate article on the expenses setting, on single characteristics, or on star tiers | **does not exist** | The characteristics category lists only research, services and a video tutorial. |
| `knowledge-base/841` (services), `knowledge-base/903` (research), the agenda article, mobile duplicates | not read | Not used. Services, research and the agenda are later phases. |

Each rule below is marked **(source)** when it comes from these notes and **(ours)** when it is our
design. Where the source gives no formula, the formula is always ours.

## Rules that every new piece of code follows (acceptance criteria)

The round 5 rules apply unchanged: `docs/next/multi-instance-hardening-brief.md`, ADR 0018 and
ADR 0019. The integrator checks each one.

- **R1. Coordination lives in the database only.**
  - Load an aggregate you change with `PESSIMISTIC_WRITE`.
  - Claim work rows with `FOR UPDATE SKIP LOCKED`.
  - Use an advisory **xact** lock for a first insert.
  - Never use `synchronized`, Java locks, in-memory shared state, `@Version` or session advisory
    locks.
- **R2. No network call inside a transaction.** Round 8 adds no synchronous remote port. If one turns
  out to be needed, it gets `@RemoteCall` and the runtime guard, and it is called before the
  transaction.
- **R3. Every retry is bounded and spread out.**
  - Events go through the outbox only (`DomainEventPublisher`). Never call `KafkaTemplate` from
    application or web code.
  - New listeners use the existing error handler (5 attempts, then the DLT) and the inbox
    (`processed_event`).
- **R4. Each mini transaction does one thing.**
  - A class that takes more than one lock documents its lock order in its Javadoc.
  - Every new lock site gets a row in the ADR 0019 lock inventory.
  - Every new job gets a row in the ADR 0019 jobs table.
- **Jobs.** Every scheduled job:
  - takes a `JobLeases` lease;
  - claims rows with `FOR UPDATE SKIP LOCKED` in batches of at most 25;
  - re-checks each claimed row in the domain;
  - releases the lease in `finally`;
  - is registered with `JobSchedules.jitteredInitialDelay`. No bare `@Scheduled`.
- **Frontend.**
  - Every response is parsed with a `zod` schema in the api module. Types come from `z.infer`, and
    additive fields are `.optional()`.
  - All server state goes through React Query, with the keys in one `<feature>Keys` object and
    invalidation after mutations.
  - Polling happens only through `refetchInterval` with a stop condition (`usePollUntilSettled`).
  - Rules live in plain, tested functions.
  - Tests use `shared/testing/render.tsx`.
- **Schema and events.**
  - New Flyway migrations take the numbers below. Never edit an applied one.
  - Each new event goes into ARCHITECTURE.md section 7 (context table, topics, catalogue, consumer
    table) with its payload record.
  - Events follow the versioning rules there: an additive optional field keeps v1.
  - **Lesson from round 7:** a consumer's zod schema and Java record must accept every value the
    producer can send. That includes `null` and absent fields: on an unpaid day Home's `revenue` and
    `costs` are `null`. Each agent writes a contract test with the producer's real JSON shape.

## Migrations (frozen numbers)

| Service | Migration | Owner |
|---|---|---|
| progression (new) | `V1__create_progression.sql`: `standing`, `standing_day`, `ranking_cursor`, `ranking_snapshot`, `ranking_entry`, `player_name` replica, `game_clock`, `outbox_event` with the relay columns, `processed_event`, `job_lease` | Agent 1 |
| operations | `V2__spending_level_and_round_trips.sql`: `spending_level_history(player_id, effective_from_game_day, level)` with its primary key on both columns, and a nullable `round_trip_minutes` on `flown_aircraft` | Agent 2 |
| home-view | `V9__home_standing_and_result_days.sql`: `home_standing`, `home_result_day`, `home_rank_day` | Agent 2 |
| world, network, fleet, wallet, player | none | – |

## A. Progression service (Agent 1, ADR 0026)

| Item | Value |
|---|---|
| Service | `services/progression-service`, package `com.airlinemanager.progression` |
| Port / schema / gateway | 8089 / `progression` / `/api/progression/**` |
| Topic it owns | `progression.standing.events.v1`, key `playerId` |
| Consumes (group `progression-service`) | `operations.result.events.v1` (`DailyResultSettled`, `DailyResultUnpaid`), `world.world.events.v1` (`GameWorldStarted`, game clock cache), `player.player.events.v1` (`PlayerCreated`, `PlayerProfileUpdated`: display names for the ranking) |

Section 12's checklist applies: `settings.gradle.kts`, `docker-compose.yml`, gateway route, CI.

### Rules (all numbers ours, tunable in `app.progression.*`, recorded in ADR 0026)

- **(source)** Stars follow the 7-day average of the structural profit and are lost when it falls.
  **(ours)** These are the definitions:
  - The **structural profit** of a game day is the `profit` of Operations' daily result: revenue
    minus costs, before any carried loss. A carried loss is a payment matter, not a result.
    Payroll, rent, loans and tax do not exist yet. When they arrive, their daily share is
    subtracted in Operations.
  - The **seven-day average** ending at game day `X` is `floorDiv(Σ profit of X−6..X, 7)`. A day
    with no stored result counts as 0, and the average is derived, never stored.
  - A player's **current** average ends at the newest stored day.
  - **Stars** are the highest level whose threshold is at most the current average, or 0 below the
    first threshold. Default thresholds per level, in CASH per day:

    | Stars | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 | 9 | 10 |
    |---|---|---|---|---|---|---|---|---|---|---|
    | Threshold | 5,000 | 20,000 | 50,000 | 100,000 | 200,000 | 400,000 | 750,000 | 1,250,000 | 2,000,000 | 3,000,000 |

    Stars go down as well as up. There is no hysteresis in round 8.
- **(source)** The ranking is filtered by three star tiers. **(ours)** Our tiers are `NONE` (0
  stars), `REGIONAL` (1–3), `CONTINENTAL` (4–6) and `GLOBAL` (7–10). We do not use the source's tier
  names.
- **(source)** The ranking orders players by the 7-day average and is refreshed at midnight.
  **(ours)** The ranking works like this:
  - After each game midnight, the ranking job builds one **snapshot** for the game day `D` that just
    ended.
  - Every player with at least one stored day in `D−13..D` is ranked by the average ending at `D`,
    highest first.
  - Ties are broken by more stars, then the earlier first stored day, then `playerId`.
  - Positions are dense: 1, 2, 3, and so on.
  - The job catches up at most one day. Older days that were missed are skipped and logged.
- **(ours)** The ranking has no airline value column in round 8, because it needs replicas of the
  wallet, the fleet and the hubs (see "Out of scope"). The name shown is the player's display name,
  from player events.
- **(ours)** When a result arrives, `Standing.recordDay(gameDay, profit)` works as follows:
  - It is idempotent per game day: the same day again changes nothing.
  - A day older than the 14-day window is ignored.
  - It keeps at most 14 days.
  - It recomputes the stars. When the level changes, and also on the first recorded day,
    `StarsChanged` is published.
  - For a `DailyResultUnpaid` without the additive `profit` (from round 7), the profit is
    `−amount`.

### Aggregates and storage

- **`Standing`** (`playerId`) holds:
  - child rows `standing_day(player_id, game_day, profit)`, at most 14;
  - `stars`, `tier`, `newest_game_day` and `first_game_day`.

  It is loaded with `PESSIMISTIC_WRITE`. The first insert happens under the advisory **xact** lock
  `progression.standing:<playerId>`.
- **`RankingSnapshot`** (`gameDay` PK, `players`) has child rows `ranking_entry(game_day, player_id,
  position, previous_position, seven_day_average, stars, tier, published)`. It is immutable once
  built, except for the `published` flag.
- **`ranking_cursor`** is a single row holding `last_ranked_game_day`, the job's work row.
- **`player_name`** is the replica `(player_id PK, display_name)`.

### Jobs

| Job | Lease | Interval (default) | Claim |
|---|---|---|---|
| `progression.ranking` | `progression.ranking` | 30 s (`app.progression.ranking-interval`) | `ranking_cursor` row `FOR UPDATE SKIP LOCKED`. If a game day ended after `last_ranked_game_day`, one mini transaction inserts the snapshot (PK `game_day` backstop) and its entries, and advances the cursor. |
| `progression.rank-publish` | `progression.rank-publish` | 5 s | `ranking_entry` rows with `published = false`, `FOR UPDATE SKIP LOCKED LIMIT 25`. Per batch, one mini transaction writes `RankRecorded` to the outbox and sets `published`. |

### Events (frozen)

| Event | Topic | Payload v1 |
|---|---|---|
| `progression.StarsChanged` | `progression.standing.events.v1` | `playerId`, `gameDay` (ISO date, the newest stored day), `stars` (int 0..10), `previousStars` (int, `null` on the first recorded day), `tier` (`NONE`, `REGIONAL`, `CONTINENTAL`, `GLOBAL`), `sevenDayAverage` (long, CASH per day) |
| `progression.RankRecorded` | `progression.standing.events.v1` | `playerId`, `gameDay`, `position` (int ≥ 1), `previousPosition` (int, `null` when not ranked the day before), `players` (int), `sevenDayAverage` (long), `stars` (int), `tier` |

### HTTP API (frozen)

| Method | Path | Result |
|---|---|---|
| `GET` | `/api/progression/standing` | `{ stars, tier, sevenDayAverage, gameDay, days: [{ gameDay, profit, recorded }], next: { stars, threshold } \| null }`. `days` lists exactly 7 days ending at `gameDay`, oldest first, and a missing day has `profit 0, recorded false`. Before the first result the answer is `200` with `stars 0, tier "NONE", sevenDayAverage 0, gameDay null, days [], next { stars: 1, threshold }`. |
| `GET` | `/api/progression/ranking?tier=&page=` | `{ gameDay, players, page, pageSize: 50, entries: [{ position, playerId, displayName, sevenDayAverage, stars, tier }], me: { …same fields… } \| null }`. `page` starts at 0. `tier` is optional and is one of the four tiers. Before the first snapshot: `gameDay null`, `entries []`. Errors: `progression.invalid_tier` (400), `progression.invalid_page` (400). |

The player comes only from the JWT. `displayName` is the only data shown about another player.

## B. Spending level, characteristics and bonuses in Operations; Home (Agent 2, ADR 0027)

**(ours) Ownership.** Operations owns the characteristics in round 8, because every input and every
effect is Operations data: fares, flown cabins, schedules, demand and costs. Later sources
(services, research, objectives) will send their points to Operations as events. Recorded in
ADR 0027, which amends the progression background brief.

### Spending level (the expenses setting)

- **(source)** An expenses scale centred on zero lowers or raises per-flight costs. **(ours)** The
  setting works like this:
  - `spendingLevel` is an int from −500 to +500, start 0, per player.
  - The player sets it with `PUT /api/operations/spending { level }`. It applies from the next game
    day and is stored in `spending_level_history`.
  - The cooldown is one game day (`operations.spending_change_cooldown`, 409). Out of range is
    `operations.spending_out_of_range` (400). Changing it is free.
  - Its first effect: every cost of the day (flight-hour, departure fee and handling) is multiplied
    by `(10,000 + level) / 10,000`, so ±5 % at ±500. It is applied to the exact sum before the
    round-7 rounding (half down).
  - Its second effect is on the characteristics below.
- The first `PUT` inserts the player's history row under the advisory **xact** lock
  `operations.spending:<playerId>`. Later changes lock the player's newest row with
  `PESSIMISTIC_WRITE`.

### Passenger characteristics (derived, never stored)

**(source)** Each characteristic is valued by a kind of route or a class and gives a bonus, on a
0..1000 scale. **(ours)** Each characteristic is a pure function `CharacteristicsRule` of one game
day's inputs:
- the player's flown segments that day (seats per class, cabin units, departures per week, round
  trip);
- the fares valid at the start of that day, with their reference fares;
- the spending level `L` valid that day.

The values are clamped to 0..1000 and rounded half up. Settling a day uses that day's values, so a
recomputation gives the same numbers. With no flight that day every value is 500. Our names:

| Characteristic | Formula (ours) | Bonus (ours, `app.operations.characteristics.*`) |
|---|---|---|
| `VALUE_FOR_MONEY` | `1000 × (1.5 − R)`. `R` is the seat-weighted mean of `fare / referenceFare` over the classes and routes flown that day. | Economy demand on routes under 3,000 km: ±8 %. |
| `COMFORT` | `2000 × P + L / 2`. `P = (2 × business + 3 × first) / cabinUnits` over the aircraft flying that day. | Business and first demand: ±10 %. |
| `RELIABILITY` | `1000 × (1 − U) / 0.4 + L / 2`. `U` is the mean utilisation of the aircraft flying that day, `min(1, departuresPerWeek × roundTripMinutes / 10,080)`. A segment without `roundTripMinutes` (from before round 8) counts as `U = 0.8`. | Economy and business demand: ±5 %. |
| `ONBOARD_EXPERIENCE` | `500 + L` | Demand of all classes on routes of 3,000 km and more: ±8 %. |
| `EXTRAS` | `1000 × E − 500 − L`. `E` is the economy share of seats over the aircraft flying that day. | Extra revenue per carried passenger and leg, from 0 at 500 to 4 CASH at 1000. Nothing below 500. |
| `SAFETY` | 500 (no source until incidents and maintenance history exist) | none in round 8 |

- **Bonus shape (ours).** A demand bonus is linear: 0 at 500, `+max` at 1000 and `−max` at 0. All
  demand bonuses that apply to a class and route are summed in basis points. The weekly base demand
  becomes `floor(base × (10,000 + bp) / 10,000)` before the fare curve.
- The fare curve is unchanged, so revenue still peaks at the reference fare. The property test of
  round 7 must still pass with any bonus.
- **(source)** The trade-offs follow the source: low fares and cheap cabins suit short routes, and
  premium cabins and spending suit long ones. **(ours)** A tight schedule (utilisation above 90 %)
  costs reliability.

### Additive changes

1. **Operations events.** `operations.DailyResultUnpaid` v1 gains `profit`, `revenue` and `costs`
   (long, additive). They are the day's figures, so Progression and Home get the profit of every
   day. A consumer that finds them absent (events from round 7) uses `profit = −amount` and leaves
   `revenue` and `costs` unknown.
2. **Operations replica.** `flown_aircraft.round_trip_minutes` is filled from the `roundTripMinutes`
   that `AircraftAssigned` already carries (round 7). It is `null` for older segments.
3. **Operations API**, the player from the JWT only:

   | Method | Path | Result |
   |---|---|---|
   | `GET` | `/api/operations/characteristics` | `{ gameDay, spendingLevel, spendingChangeableAt, values: { VALUE_FOR_MONEY, COMFORT, RELIABILITY, ONBOARD_EXPERIENCE, EXTRAS, SAFETY }, bonuses: { economyShortHaulPercent, premiumPercent, economyBusinessPercent, longHaulPercent, extrasPerPassenger, costPercent } }`. The values are for the current game day; the percentages are numbers with up to 2 decimals, negative for a malus. |
   | `PUT` | `/api/operations/spending` `{ level }` | `200` with the characteristics response. Errors: `operations.spending_out_of_range` (400), `operations.spending_change_cooldown` (409, with `changeableAt`). |

4. **Home** (`V9`). `GET /api/home/me` gains these additive fields:
   - `"standing": { "stars", "tier", "sevenDayAverage", "gameDay", "position", "players", "positions": [{ "gameDay", "position" }] }`.
     It comes from `StarsChanged` and `RankRecorded`. `positions` holds the last 7 ranked days,
     oldest first. `position` and `players` are `null` until the first `RankRecorded`, and the whole
     block is `null` until the first progression event.
   - In the existing `operations` block, `"lastSevenDays": [{ "gameDay", "profit" }]`, oldest first,
     from both result events.
     - An unpaid day uses the additive `profit`, or `−amount` without it.
     - When the additive fields are present, `revenue` and `costs` of an unpaid day are now filled
       in. They stay `null` for round 7 events.

   The inbox works by `eventId`, the existing projection lock covers it, and only the latest game
   day of each kind is kept.

## C. Frontend (Agent 3, ADR 0028)

- **Home.**
  - A stars and tier badge from `standing`, with a "no stars yet" state.
  - A 7-day results strip from `operations.lastSevenDays`, profit in green and loss in red.
  - The ranking position with its 7-day trend from `standing.positions`.
  - Every field is optional, and `null` is tolerated.
- **A `/standing` page** (`features/progression`) shows:
  - the stars, the 7 days behind the average and the next threshold;
  - the ranking table with a tier filter and pages of 50;
  - the player's own row highlighted, and pinned when it is off the page.
- **A characteristics panel on `/operations`.**
  - It shows the six values, each with its bonus in words.
  - It has a spending-level control bounded to −500..+500. The cooldown is shown in game time, and
    the control states that the change applies from the next game day.
  - The colour rule for a value (malus, neutral, bonus) and the bonus wording are plain tested
    functions.
- **Keys and invalidation.**
  - `progressionKeys` holds every progression key.
  - The operations keys gain `characteristics`.
  - A spending change invalidates the characteristics and the route markets.
- **Routing.** The routes and the action dock link are registered in `paths.ts` and `App.tsx`.

## Ownership and files (disjoint)

| Agent | Branch | Owns |
|---|---|---|
| 1 | `feature/progression-service` | `services/progression-service/**`. For the new service: `settings.gradle.kts`, the root `build.gradle.kts` list, `docker-compose.yml`, the gateway route (three yml files, `GatewayProperties`, `WebClientConfig`, `ProxyController` and its test), the CI image matrix, `scripts/local`, `.env.example` and README. Also ADR 0026, ARCHITECTURE.md section 3 (context row and language) and section 7 (progression rows), and the ADR 0019 inventory and jobs rows for progression. |
| 2 | `feature/progression-upstream` | `services/operations-service/**` (`V2`, spending level, characteristics, bonuses, additive `DailyResultUnpaid` fields, API) and `services/home-view-service/**` (`V9`, listeners for `progression.standing.events.v1`, the Home blocks). Also ADR 0027 and the ADR 0017 and ADR 0023 amendments, ARCHITECTURE.md section 6 (Home contract) and the section 7 rows of the changed operations event plus the new Home consumer row, and the ADR 0019 rows for the new operations and home-view lock sites. |
| 3 | `feature/progression-ui` | `frontend/web/**` only; ADR 0028; ARCHITECTURE.md section 6 frontend tree. |

Each agent writes `docs/decisions/agent-<name>.md` and a `docs/decisions/DONE-<name>.md` with a
"not verified locally" list.

Expected conflicts:
- ARCHITECTURE.md (different sections);
- the ADR 0019 tables (keep both sides);
- `docker-compose.yml`, which only Agent 1 touches;
- the frontend action dock and route table.

Home declares only its DLT topic for `progression.standing.events.v1`. Progression declares the
source topic, and compose has `KAFKA_AUTO_CREATE_TOPICS_ENABLE=false`.

## Tests that CI must run

- **Domain.**
  - Progression:
    - star level just under and exactly at each threshold, and stars going down;
    - the average with missing days, and a negative average (`floorDiv`);
    - ranking order with each tie-break, and dense positions;
    - the 14-day window, and a repeated or old day ignored.
  - Operations:
    - each characteristic at its bounds and at the clamps, including the spending level at ±500;
    - each bonus at 0, 500 and 1000;
    - the cost multiplier and its rounding;
    - the revenue peak still at the reference fare with bonuses (property test);
    - the spending cooldown.
- **Application with fakes.**
  - Progression:
    - a week of results gives stars, with `StarsChanged` on the first day and on each change;
    - an unpaid day with and without the additive `profit`;
    - the ranking runs once per game day and catches up one day only;
    - `RankRecorded` is published in batches with the published flag.
  - Operations:
    - a spending change applies from the next day;
    - a settled day uses that day's spending level and characteristics;
    - a recomputation gives the same numbers.
- **Testcontainers.**
  - Two ranking-job instances build each snapshot exactly once, and every entry is published once.
  - Standing through Kafka from real operations payloads, round 7 and round 8 shapes.
  - Home `home_standing`, `home_rank_day` and `home_result_day` through Kafka.
  - Operations `V2` on round 7 rows (segments keep `null` round trips), and settlement with a
    spending level.
- **ArchUnit.** The round 5 rule classes (`ArchitectureTest`, `NoRemoteCallInTransactionRulesTest`,
  `CoordinationSourceRulesTest`) are copied to progression-service.
- **Frontend.**
  - Schema tests with a valid and an invalid sample per response, including the absent and `null`
    variants.
  - The stars badge, the tier filter and paging, and the pinned own row.
  - The spending control bounds and cooldown.
  - The value colour rule and the bonus wording.
  - The 7-day strip.
- **e2e smoke, extended.**
  - After the round 7 steps, wait for `/api/progression/standing` to have a `gameDay` and a day with
    a positive profit.
  - Wait for `/api/progression/ranking` to list the player's own entry (`me.position ≥ 1`).
  - Check that `PUT /api/operations/spending {level: -100}` answers 200 and that a second change
    answers 409 `operations.spending_change_cooldown`.
  - Check that Home's `standing` is not `null`.
  - CI already runs a fast world (round 7). Add the progression ranking interval to the e2e
    environment if it is lowered.

## Out of scope

- The agenda and objectives, with their rewards and claims.
- The airline name, description, logo, renaming and public profile.
- Airline value, and with it the ranking's value column.
- Services and research as sources of characteristics, and cargo characteristics.
- `SAFETY` bonuses.
- Staff, payroll, loans, rent and taxes in the structural profit.
- Hysteresis on stars.
- Unlocks by stars (maps).
- Premium currency.
- Alliances.
