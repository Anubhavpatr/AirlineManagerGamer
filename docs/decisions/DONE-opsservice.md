# DONE: Agent 1, operations-service (round 7)

Branch `feature/operations-service` (not pushed). Contract: `docs/next/round-7-brief.md`, section B.
Reasoning for every choice: `docs/decisions/agent-opsservice.md` (decisions 1–28). Durable record:
ADR 0017.

## Built

- **`services/operations-service`** (port 8088, schema `operations`), hexagonal:
  - domain (pure Java): `DemandModel`, `CostModel`, `RouteDayCalculator`, `MarketEstimator`,
    `DaySettlement`, `GameClock` / `GameCalendar`, `WeeklyDepartures`, `FlownSegment`, aggregates
    `RouteMarket`, `DailyResult`, `MarketStudy`, `SettlementCursor`, UUID v5 `SettlementRequestIds`,
    events and domain exceptions;
  - application: replication of routes, flown aircraft and the game clock (inbox), markets and fare
    changes, simulations and audits (World `@RemoteCall` port called before the transaction),
    settlement (claim, settle next day, catch-up limit), wallet answers, study timeout;
  - adapters: JPA persistence (advisory xact locks, `PESSIMISTIC_WRITE`, `FOR UPDATE SKIP LOCKED`
    claims), outbox publisher (events and wallet commands), four Kafka listeners (5 attempts, DLT
    per consumed topic), World ACL, two jobs with `JobLeases` and jittered start, REST API with
    `ProblemDetail` errors (503 + `Retry-After` when the database is busy);
  - `V1__create_operations.sql` with `outbox_event` (relay columns), `processed_event`, `job_lease`;
  - `application.yml` with the three DB timeouts, `local` and `docker` profiles, every number in
    `app.operations.*`; Dockerfile.
- **Wiring:** `settings.gradle.kts`, root `build.gradle.kts` service list, `docker-compose.yml`
  (service on 8088, gateway `depends_on`), gateway route `/api/operations/**` (three profiles,
  `ProxyControllerTest` extended), CI image matrix, `scripts/local/start-all.ps1` and `status.ps1`,
  `.env.example` (`OPERATIONS_DB_URL`, `APP_ROUTES_OPERATIONSSERVICEURL`), README (layout, routes,
  ports, schemas). `docker-compose-small.yml` lists no services: unchanged.
- **Docs:** ADR 0017; ARCHITECTURE.md section 3 (context row, 12 language terms) and section 7
  (topics, three catalogue rows, four consumer rows); ADR 0019 (10 inventory rows, 2 job rows).

## Checked locally

- `./gradlew :services:operations-service:build`: **passes** (155 tests: domain incl. the
  revenue-peak property test, application with in-memory fakes, listeners with and without the
  round 7 fields, publisher mapping, web slice, World ACL parsing, study result JSON round trip,
  Kafka error classification, ArchUnit `ArchitectureTest`, `NoRemoteCallInTransactionRulesTest`,
  `CoordinationSourceRulesTest`).
- `./gradlew :services:gateway-service:test`: passes.
- `./gradlew build` for the whole repository: passes **except `fleet-service` test compilation**,
  which already fails on this branch's base (`ScheduleAircraftUseCaseTest` calls an old
  `HandleWalletAnswerService` constructor, from the round 6 merge). No fleet file is changed on
  this branch; not mine to fix (ownership). Everything else builds with that task excluded.

## Not verified locally (needs CI)

Docker, Compose and Testcontainers were not run (standing rule). CI must run:

- `./gradlew integrationTest`: `ReplicasAndMarketsIntegrationTest` (V1 migration, replicas from
  network and fleet payloads with and without the round 7 fields, fare change and cooldown, route
  closed), `SettlementIntegrationTest` (four concurrent settlers including the leased job: each
  player-day exactly once; refused debit → `UNPAID`, loss carried and paid the next day),
  `StudiesIntegrationTest` (paid simulation, timeout then late debit → refund, audit through the
  World stub, unknown airport).
- Hibernate `ddl-auto: validate` against V1, notably `flown_aircraft.departures INT[]` mapped as
  `int[]` with `@JdbcTypeCode(SqlTypes.ARRAY)` and `market_study.result JSONB`.
- The `operations-service` image build and the e2e stack starting with the new service.

## Contract deviations and interpretations

All additive or interpretations of unspecified points; none changes a frozen name, field or code.

- Per-class API values are `{economy, business, first}` objects; `estimatedDailyProfit` is one
  number per route; estimates average the 7 weekdays (decision 14).
- Additive response fields: `carriedLoss` on results; `routeId`, `from`, `to` on studies.
- `cabinUnits` is not on the frozen `AircraftAssigned` field list: derived as economy + 2 × business
  + 3 × first (ADR 0011 cabin rule); a `cabinUnits` field is used if a producer ever sends it.
- A departure belongs to the game day of its own minute; a segment counts departures whose game
  instant lies in `[from_game, to_game)` (exact instead of "pro rata").
- Empty game days are recorded as zero results and settled at once (`DailyResultSettled` with zeros).
- Malformed ids in paths answer 404; a fare ≤ 0 is `operations.fare_out_of_range`.
- `days` on `/results` is limited to 1..60 (400 `request.invalid` outside).
- Audits have no hub check (Operations has no hub data); same fee rule.
- The brief's extended e2e smoke (revenue credit through the whole stack) is **not** written here:
  it needs Agent 2's Fleet fields and a fast world speed in the e2e environment. To do at
  integration after both branches merge.

## For the other agents

- Agent 2: Operations reads `fromMarketSize` / `toMarketSize` on `RouteOpened` and `economy`,
  `business`, `first`, `cruiseKmh`, `distanceKm` (plus the round 6 `departures`) on
  `AircraftAssigned`; without them, sizes are 5 and no segment is opened (WARN). World's
  `AirportResponse.marketSize` is read for audits (missing = 5). Home's `home_operations` can
  consume `operations.result.events.v1` (payloads in ARCHITECTURE.md section 7).
- Agent 3: response shapes as in decision 14; `loadFactor` is a fraction with 4 decimals;
  `faresChangeableAt` and study `gameDay` are game time; 409 `operations.fare_change_cooldown`
  carries `changeableAt`.
