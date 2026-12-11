# DONE: Agent 2, feat/fleet-world-home (phase 6a, world + home-view)

## Result

- `./gradlew :services:world-service:build :services:home-view-service:build`: **pass** (unit, web-slice, ArchUnit).
- `integrationTest` for both (Docker available): **pass**. world 3/3; home-view 15/15, of which the new
  `HomeViewFleetIntegrationTest` is 4/4. Its envelopes follow the frozen contract.
- Not pushed, not merged. No changes to fleet-service, network-service, the gateway, compose, CI,
  settings.gradle.kts or frontend.

## Commits

1. `feat(world)`: `RunwayCategory` + `Airport.runwayCategory()` + `AirportResponse.runwayCategory`
2. `feat(home-view)`: `fleet.aircraft.events.v1` → `home_fleet` (V4), listener, use case, DLT topic
3. `feat(home-view)`: additive `fleet` in `GET /api/home/me`
4. `docs`: ADR 0012, amendment lines in ADR 0004/0005, ARCHITECTURE.md §6 + §7 home-view row, decision log
5. `docs`: this report

## Files

**world-service**
- new `domain/model/RunwayCategory.java`; `domain/model/Airport.java` (+`runwayCategory()`);
  `adapter/in/web/AirportResponse.java` (+`int runwayCategory`, additive)
- tests: new `domain/RunwayCategoryTest` (every boundary 999/1000 … 3399/3400, monotonic, invalid);
  `WorldControllerTest` (field on list + single, category 1 and 10); `WorldServiceIntegrationTest`
  (field present, 1..10). No test built `AirportResponse` directly (it is package-private).

**home-view-service**
- `db/migration/V4__create_home_fleet.sql`
- domain: `HomeFleet` (counters, `Change` APPLIED/CLAMPED/STALE)
- application: `FleetEventFact`, `ProjectFleetUseCase`, `GetHomeFleetQuery`, `HomeFleetRepository`,
  `ProjectFleetService`, `GetHomeFleetService`; `ProjectionOutcome` gains `CLAMPED`
- adapters: `FleetEvents`, `FleetEventsListener`, `HomeFleetJpaEntity`, `HomeFleetSpringDataRepository`,
  `HomeFleetPersistenceAdapter`; `HomeController` and `HomeResponse` (+`fleet`)
- config: `UseCaseConfig` (2 beans), `KafkaTopicConfig` (+`fleet.aircraft.events.v1.home-view-service.dlt`)
- tests: `HomeFleetTest`, `ProjectFleetServiceTest` (delivered, assigned, unassigned, reassign, duplicate,
  replay, stale, clamp both ways, per player), `InMemoryHomeFleetRepository`, `FleetEventsListenerTest`,
  `HomeControllerTest` (+fleet, null by default), `HomeViewFleetIntegrationTest`

**docs**: `docs/adr/0012-runway-category-and-home-fleet.md`, `docs/adr/0004-home-view.md`,
`docs/adr/0005-world-context.md`, `ARCHITECTURE.md`, `docs/decisions/agent-fleetworld.md`, this file.

## Decisions (full table in docs/decisions/agent-fleetworld.md)

- Thresholds exactly as frozen. Monotonic, derived, no migration.
- Counters change once per `eventId` (inbox). Following the routes projection, an event with an
  `occurredAt` **strictly earlier** than the stored `event_at` is ignored. Equal times are applied,
  so a reassign pair with the same timestamp nets to 0.
- Clamp to `0 <= unassigned <= aircraft`. The clamped event still counts as applied, and the listener logs a WARN.
- `fleet` is read by a separate `GetHomeFleetQuery` after the dashboard, so `404 home.not_ready` still wins.
- `routes[].aircraft` is not added (left for 6b).

## Contract questions (nothing changed in the frozen contract)

1. **Stale guard on counters (please review).** I followed the routes projection as instructed.
   For delta counters, though, a dropped "stale" event is lost for good. Here is a case where it
   happens even though events stay in key order: fleet-service could set `occurredAt` in two
   concurrent transactions on two aircraft of the same player and commit them in the opposite
   order. The outbox then publishes them in commit order, so the later-stamped event goes out
   first. If ADR 0011 cannot rule this out, drop the `isBefore` check in `HomeFleet.apply`. That
   is one line, plus the test `anOlderEventIsStaleAndChangesNothing` /
   `anOlderEventWithANewIdIsStale`, and inbox-once alone is then enough. The clamp keeps the count
   from going negative either way.
2. The frozen payloads do not say whether `aircraftId` is a UUID. home-view requires a UUID string
   (`home.invalid_aircraft_id` → DLT otherwise). Agent 1 must confirm.

## For Agent 4 (integrator)

- **ARCHITECTURE.md conflicts:** I added one line block in §6 (`home_fleet` columns, `"fleet"` in the
  JSON, an additive note) and one row at the end of the §7 consumers table (home-view / fleet).
  Agent 1 adds the fleet event/topic rows and its own consumer rows. Keep both.
- **ADR numbering:** 0012 is mine. It refers to ADR 0011 (Agent 1) as the producer side.
- **Topic:** home-view declares only its DLT. fleet-service must declare `fleet.aircraft.events.v1`
  (compose disables auto-create). Until then the listener waits without failing.
- **Frontend (Agent 3):** reads `fleet.aircraft` / `fleet.unassigned` and must handle `fleet: null`.
- **Smoke test:** after a purchase is delivered, `/api/home/me` shows `fleet.aircraft` +1 and
  `unassigned` +1. Assigning lowers `unassigned`, and closing the route raises it again.
- **Existing quirk, not changed:** every home-view `@KafkaListener` has an `id`, and with Spring
  Kafka's default `idIsGroup=true` that id is also the actual consumer group (for example
  `home-view-fleet-events`), not `home-view-service`. DLT names use `home-view-service`. The new
  listener does the same thing as the others. Fix it across the board in a separate change if
  the documented group matters.
