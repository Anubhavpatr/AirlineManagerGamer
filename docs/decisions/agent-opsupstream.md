# Decision log: Agent 2 (round 7 upstream changes and Home, branch `feature/operations-upstream`)

The project owner pre-approved every option marked "(Recommended)". Each decision lists the
question, the options, what was chosen and why. The contract is
[`docs/next/round-7-brief.md`](../next/round-7-brief.md), section A; the binding design is
[ADR 0023](../adr/0023-operations-upstream-and-home.md).

## Plan

Every change is **additive and optional**: an old consumer ignores the new fields, and a new
consumer must accept an old event without them.

1. **World** (no migration): a pure `MarketSizeRule` (nine thresholds, sizes 1..10) next to
   `TrafficStarsRule`, part of `AirportMarketRules`, configured by
   `app.world.market.market-size-from`. `AirportView` and `AirportResponse` gain `marketSize`.
   Unit tests at every boundary; web-slice and Testcontainers checks of the field.
2. **Network** (`V7__route_market_sizes.sql`): the World ACL reads `marketSize` (optional) into
   `AirportProfile`; `OpenRouteService` looks up both airports before the transaction (R2 unchanged);
   `Route` keeps `fromMarketSize` / `toMarketSize` (nullable) from the request and puts them on
   `RouteOpened`; `RouteOpenedPayloadV1` gains both fields, left out of the JSON when unknown.
   The network audit endpoints answer with `Deprecation` and `Link` headers and keep working.
3. **Fleet** (no migration): `AircraftAssigned` and its payload gain `economy`, `business`, `first`,
   `cruiseKmh`, `roundTripMinutes`, `distanceKm`. Reschedule keeps Unassigned-then-Assigned.
4. **Home** (`V8__home_operations.sql`): `home_operations`, a `ProjectOperationsUseCase` fed by an
   `OperationsEventsListener` on `operations.result.events.v1` (inbox by `eventId`, advisory lock
   per player, latest game day wins), its DLT topic bean, and the additive `operations` block of
   `GET /api/home/me`.
5. Docs: ADR 0023; amendments to ADR 0008, 0011, 0014, 0015; the ADR 0019 lock inventory row of
   home-view; ARCHITECTURE.md section 6 (Home contract) and the section 7 rows of `RouteOpened`,
   `AircraftAssigned` and the new Home consumer.
6. Tests per the brief; run `./gradlew :services:{world,network,fleet,home-view}-service:build`.

## Decisions

| # | Question | Options | Chosen | Why |
|---|---|---|---|---|
| 1 | Default market-size thresholds (yearly passengers for sizes 2..10) | (a) **The deciles of the seeded airports, rounded: 1 M, 2.5 M, 5 M, 8 M, 14 M, 20 M, 29 M, 41 M, 57 M (Recommended)**; (b) a geometric series | (a) | Each size then holds about a tenth of our ~250 airports, so demand (`60 × fromSize × toSize`) spreads over the whole range. Numbers are ours; configurable. |
| 2 | Where the rule lives | (a) **`MarketSizeRule` + `MarketSize` value object in `world.domain.model`, a third member of `AirportMarketRules` (Recommended)**; (b) a field of `TrafficStarsRule` | (a) | Same shape as `TrafficStarsRule`/`TaxPerFlightRule`; the two-argument `AirportMarketRules` constructor is kept (defaults the size rule) so existing callers and tests do not change. |
| 3 | Configuration key | (a) **`app.world.market.market-size-from` (exactly nine, positive, strictly increasing; missing → default) (Recommended)** | (a) | Mirrors `traffic-stars-from`. Invalid values stop the start-up. |
| 4 | Network ACL: World answers without `marketSize` (older World in a rolling deploy) | (a) **Optional: `null` in `AirportProfile`; present but outside 1..10 → `network.airports_unavailable` like the other numbers (Recommended)**; (b) required | (a) | The contract says the field is additive and Operations treats a missing size as 5; a route must still open against an older World. |
| 5 | Which network domain type carries the size | (a) **`MarketSize` value object (1..10) in network's domain; `AirportProfile` gains a nullable `marketSize`, with the old constructor kept (Recommended)**; (b) add it to `AirportMarket` | (a) | `AirportMarket` is the hub/audit snapshot that is persisted (no migration for hubs or audits this round); the profile is the ACL's answer. |
| 6 | Origin size: the hub snapshot has none | (a) **`OpenRouteService` also looks up the origin through the ACL (cached, before the transaction) (Recommended)**; (b) add a column to `hub` | (a) | No hub migration is in the frozen list; the lookup is cached for the life of the process and stays outside the transaction (R2). An unknown origin (World lost the airport) gives a null size, not an error; World unreachable → `503 network.airports_unavailable`, as for the destination. |
| 7 | How the route keeps the sizes | (a) **`Route.request` takes a `RouteMarketSizes(from, to)` (each nullable); `restore` reads them; `V7` adds `from_market_size`, `to_market_size` (nullable, `CHECK 1..10`) (Recommended)** | (a) | Nullable for routes requested before round 7 and for a rolling deploy (expand step), as V3 did. |
| 8 | Unknown sizes on `RouteOpened` | (a) **Left out of the JSON (`@JsonInclude(NON_NULL)` on the two fields only) (Recommended)**; (b) explicit `null` | (a) | The brief: "routes from before round 7 publish nothing new". Consumers treat missing or null alike (Jackson), so both shapes are valid; the contract test checks both. |
| 9 | Deprecating the network audit endpoints | (a) **Every `/api/network/audits` answer gets `Deprecation: true` and `Link: </api/operations/audits>; rel="successor-version"`; `POST` keeps working; docs say read-only for clients (Recommended)**; (b) refuse `POST` | (a) | The task: "deprecated in docs and responses only (no removal)"; the frontend moves to Operations (Agent 3). Refusing `POST` would break a client mid-deploy. |
| 10 | `AircraftAssigned` field types | (a) **`economy`, `business`, `first`, `cruiseKmh` int; `roundTripMinutes`, `distanceKm` long (Recommended)** | (a) | Same types as the domain (`CabinLayout`, `ModelSnapshot.cruiseKmh`, `RoundTrip.minutes`, `OwnedRoute.distanceKm`). Cabin units are not added: they are `economy + 2 × business + 3 × first`, and the brief's field list is frozen. |
| 11 | `unpaid` in the Home block | (a) **Boolean (Recommended)**; (b) the unpaid amount | (a) | Agent 3's plan (`docs/decisions/agent-opsui.md` on `feature/operations-ui`, decision 10) reads `unpaid: true` as a warning flag. |
| 12 | Home figures of an unpaid day (`DailyResultUnpaid` carries only `amount`) | (a) **`profit = −amount`, `revenue` and `costs` null, `unpaid = true` (Recommended)**; (b) `revenue 0`, `costs amount` | (a) | (b) invents numbers. The amount is the loss the player owed that day (including a carried loss), which is what the chip shows. Flagged for Agent 3/4: the web schema must accept `null` revenue and costs. |
| 13 | Ordering of operations events | (a) **Newer `gameDay` wins; the same day → the later `occurredAt` wins; anything else is stale (Recommended)** | (a) | The brief: "latest game day only (an older day is ignored)". One day is either settled or unpaid, so the same-day rule only orders replays. |
| 14 | Lock for the operations projection | (a) **The same approach as the other Home tables: `HomeOperationsRepository.lockForProjection`, advisory xact lock `home.operations:<playerId>`; one word added to the existing ADR 0019 home-view row (Recommended)**; (b) reuse the dashboard's lock key | (a) | Same pattern as `home.fleet`; independent of player and wallet projections, so no extra contention. |
| 15 | Topic declaration for `operations.result.events.v1` | (a) **Home declares only its DLT, as for every other source topic; Agent 1's service declares the topic (Recommended)** | (a) | Topic ownership stays with the producer; the consumer finds it when it appears. |
| 16 | Payload fields Home reads | (a) **Settled: `playerId`, `gameDay`, `revenue`, `costs`, `profit`; Unpaid: `playerId`, `gameDay`, `amount`; unknown fields ignored (Recommended)** | (a) | `passengers`, `routes` and `reason` are not shown on Home. A missing required field → non-retryable (DLT). |
| 17 | V8 column types | (a) **`game_day DATE NOT NULL`, `revenue`, `costs` `BIGINT NULL`, `profit BIGINT NOT NULL`, `unpaid BOOLEAN NOT NULL`, `event_at TIMESTAMPTZ NOT NULL` (Recommended)** | (a) | Whole CASH as `long`; nullable revenue/costs per decision 12. |
| 18 | Migration tests | (a) **Plain JDBC + Flyway `target` on a Testcontainers Postgres, as `ScheduledDepartureMigrationTest` (Recommended)** | (a) | Existing pattern; seeds rows at the previous version and checks the new columns and constraints. |
| 19 | `./gradlew :services:fleet-service:build` already failed on this branch before any round 7 change: `ScheduleAircraftUseCaseTest` called the old four-argument `HandleWalletAnswerService` constructor and `AircraftSaleControllerTest` lacked a `ScheduleAircraftUseCase` mock (round 6 merge leftovers) | (a) **Fix both tests the way their sibling tests already do (`INSTANT_DELIVERY` + the delivery job; one `@MockBean`), in a separate commit (Recommended)**; (b) leave them failing | (a) | The fast check is part of the definition of done; the fixes change tests only, in the service I own, and copy existing patterns. |
