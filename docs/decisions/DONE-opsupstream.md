# DONE: round 7 upstream changes and the Home daily result (Agent 2)

Branch `feature/operations-upstream`, not pushed. Contract: `docs/next/round-7-brief.md` section A.
ADR: `docs/adr/0023-operations-upstream-and-home.md`. Decisions: `docs/decisions/agent-opsupstream.md`.

**Not verified locally** against Postgres or Kafka: no Docker was run, as instructed. The
Testcontainers tests are written and compile; CI has to run them (list below).

Fast checks run and green (unit, web-slice, ArchUnit):
`./gradlew :services:world-service:build :services:network-service:build :services:fleet-service:build :services:home-view-service:build`.

## What changed, per service

### world-service (no migration)
- `MarketSize` (1..10) and `MarketSizeRule` (nine thresholds; defaults 1 M, 2.5 M, 5 M, 8 M, 14 M,
  20 M, 29 M, 41 M, 57 M) in `domain.model`; third member of `AirportMarketRules` (the two-argument
  constructor is kept).
- `app.world.market.market-size-from` in `MarketProperties` and `application.yml`.
- `AirportView.marketSize` and the additive `AirportResponse.marketSize`.

### network-service (`V7__route_market_sizes.sql`)
- `MarketSize`, `RouteMarketSizes` value objects; `AirportProfile.marketSize` (nullable, old
  constructor kept for hub and audit snapshots).
- World ACL reads the optional `marketSize` (absent → unknown; outside 1..10 → `network.airports_unavailable`).
- `OpenRouteService` looks up the origin too (for its size), before the transaction, cached.
- `Route` keeps the sizes (`request`/`restore` take `RouteMarketSizes`); `RouteOpened` carries them.
- `RouteOpenedPayloadV1` gains `fromMarketSize`, `toMarketSize`, omitted from the JSON when unknown.
- `V7`: `from_market_size`, `to_market_size` on `route`, nullable, `CHECK 1..10`, no backfill.
- `/api/network/audits`: every answer has `Deprecation: true` and a `Link` to
  `/api/operations/audits`; behaviour unchanged.

### fleet-service (no migration)
- `AircraftAssigned` (event and `AircraftAssignedPayloadV1`) gains `economy`, `business`, `first`,
  `cruiseKmh`, `roundTripMinutes`, `distanceKm`. A reschedule still re-publishes Unassigned then
  Assigned, now with the full fields.
- Repaired two round 6 merge leftovers that broke `fleet-service:build` before this round (tests
  only, separate commit; decision 19): `ScheduleAircraftUseCaseTest` and `AircraftSaleControllerTest`.

### home-view-service (`V8__home_operations.sql`)
- `home_operations` table, `HomeOperations` projection, `ProjectOperationsUseCase` / service,
  `GetHomeOperationsQuery`, `HomeOperationsRepository` + JPA adapter (advisory lock
  `home.operations:<playerId>`).
- `OperationsEventsListener` on `operations.result.events.v1` (`DailyResultSettled`,
  `DailyResultUnpaid` v1), its DLT topic bean, the shared error handler.
- `GET /api/home/me`: additive `operations { gameDay, revenue, costs, profit, unpaid }`, `null`
  until the first result.

### Docs
- ADR 0023 (new); amendments to ADR 0008, 0011, 0014, 0015; ADR 0019 home-view lock row
  (`Operations` added); ARCHITECTURE.md section 6 (table list, contract JSON, `operations` text) and
  section 7 (`RouteOpened` and `AircraftAssigned` catalogue rows, new Home consumer row).

## What needs CI (Testcontainers, not run here)

| Service | Test | Checks |
|---|---|---|
| world | `WorldServiceIntegrationTest` (extended) | `marketSize` over HTTP; every seeded airport's size equals the rule's |
| network | `RouteMarketSizesIntegrationTest` (new) | `RouteOpened` over Kafka with both sizes, with none (older World), with one; stored columns; audit deprecation headers over HTTP |
| network | `RouteMarketSizesMigrationTest` (new) | V7 on round 6 routes in every status: data kept, sizes null; checks 1..10 |
| network | `NetworkServiceIntegrationTest`, `HubsAndAuditsIntegrationTest`, `CoordinationIntegrationTest` | unchanged, but the World stub now sends `marketSize` and has two more airports (NRT, ICN) |
| fleet | `FleetServiceIntegrationTest` (extended) | `AircraftAssigned` payload over Kafka has the six new fields |
| home-view | `HomeViewOperationsIntegrationTest` (new) | `home_operations` through Kafka: null before, settled, unpaid, stale older day, duplicate, DLT for bad shapes |
| home-view | `HomeOperationsMigrationTest` (new) | V8 on round 6 rows: old rows untouched, table empty, checks |

## Contract deviations and notes for the integrator (Agent 4)

1. **Origin lookup** (ADR 0023, difference 1): the brief says Network already loaded both airports;
   it loaded only the destination. It now looks up the origin too, cached, before the transaction
   (R2 kept). No hub migration was added.
2. **Home `operations` on an unpaid day**: `unpaid` is a boolean (matches Agent 3's plan,
   `agent-opsui.md` decision 10). `DailyResultUnpaid` carries only `amount`, so `profit = −amount`
   and **`revenue` and `costs` are `null`**. The web zod schema (Agent 3) must accept `null` for
   those two fields, otherwise the whole Home response fails to parse on an unpaid day.
3. **`RouteOpened` without sizes omits the fields** rather than sending `null` (brief: "publish
   nothing new"). Agent 1's reader must treat a missing field as 5 (Jackson gives `null` for a boxed
   field; a primitive `int` would give 0 — use `Integer`).
4. **`AircraftAssigned` has no `cabinUnits`**; Operations derives it as `economy + 2 × business +
   3 × first` (the frozen field list has no cabin units).
5. **Topic ownership**: Home declares only `operations.result.events.v1.home-view-service.dlt`. The
   source topic must be declared by operations-service (Agent 1); with
   `KAFKA_AUTO_CREATE_TOPICS_ENABLE=false` in docker-compose Home waits for it.
6. ARCHITECTURE.md: I changed section 6 and the section 7 rows of `RouteOpened`, `AircraftAssigned`
   and one new consumer row; Agent 1 edits other rows of section 7 (expected merge conflict, same file).
