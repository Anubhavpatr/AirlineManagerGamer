# Decisions log: Agent 2, phase 6a (world runway category + home-view fleet counters)

Choices made under the standing approval ("Recommended" option chosen without asking).

| # | Question | Options | Chosen | Why |
|---|---|---|---|---|
| 1 | Runway thresholds | (a) exactly the brief's table, monotonic (Recommended); (b) tune them | (a) 0/1000/1300/…/3400 m | Frozen contract; Fleet and frontend code against it. A test asserts monotonicity and round-trip. |
| 2 | Store or derive the category | (a) derive from `runwayMeters`, no migration (Recommended); (b) column | (a) | Brief says derived; no drift, no data migration on tuning. |
| 3 | `RunwayCategory` shape | (a) record `RunwayCategory(int value)` with `forRunwayMeters` and `minimumRunwayMeters` (Recommended); (b) enum | (a) | Matches `GameSpeed`; `value()` is what the HTTP field carries. |
| 4 | Ordering guard for fleet counters | (a) inbox-once **and** ignore strictly older `occurredAt`, like the routes projection (Recommended in the prompt, conditional on routes doing it); (b) inbox-once only | (a) | The routes projection (ADR 0009 decision 2) ignores older events, so (a) keeps Home projections consistent. Trade-off recorded in ADR 0012 decision 3 and flagged in the final report. |
| 5 | Clamp scope | (a) clamp `0 <= unassigned <= aircraft`, log WARN, still apply (Recommended); (b) only `>= 0`; (c) send to DLT | (a) | Prompt requires never below 0; the upper bound keeps the table's CHECK invariant valid. DLT would block the player's partition for a valid event. |
| 6 | Where WARN is logged | (a) listener, from a new `ProjectionOutcome.CLAMPED` (Recommended); (b) application service | (a) | `ArchitectureTest` allows only `java..` and `@Transactional` in application; SLF4J lives in adapters. |
| 7 | Read path for `fleet` | (a) new `GetHomeFleetQuery`, called after the dashboard (Recommended); (b) into `HomeDashboard` | (a) | Same as routes (ADR 0009 decision 5); keeps `home.not_ready` behaviour and leaves `HomeDashboard` untouched. |
| 8 | Lock | (a) advisory lock `home.fleet:<playerId>` after inbox (Recommended); (b) none | (a) | ADR 0001; same shape as the route projection. |
| 9 | Payload fields read | (a) `aircraftId` + `playerId` only, unknown ignored, both validated as UUIDs (Recommended); (b) full records per type | (a) | Home needs nothing else; bad ids go to the DLT. |
| 10 | Listener id / group | (a) follow existing listeners: `@KafkaListener(id = "home-view-fleet-events")` (Recommended); (b) `idIsGroup = false` | (a) | Consistency with the four existing listeners. Note for the integrator: with Spring Kafka's default `idIsGroup = true`, every home-view listener id is also its actual consumer group; the DLT names use the configured `home-view-service`. Pre-existing, not changed here. |
| 11 | Migration number | next free: `V4__create_home_fleet.sql` | V4 | V1–V3 exist. |
| 12 | `routes[].aircraft` | (a) not in 6a (Recommended); (b) add | (a) | Needs an assignment replica per route; brief allows deferring to 6b. |
| 13 | New files vs shared ones | (a) new `FleetEvents`, `InMemoryHomeFleetRepository`, `HomeViewFleetIntegrationTest` (Recommended); (b) extend `SourceEvents` / `InMemoryFakes` / existing IT | (a) | Avoids merge conflicts with other agents. |
| 14 | ARCHITECTURE.md scope | Only section 6 (Home contract + `home_fleet` columns) and the home-view consumer row in section 7 | as stated | Agent 1 owns the fleet event/topic rows. |
