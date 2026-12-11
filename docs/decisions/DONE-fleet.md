# DONE: fleet-service (Agent 1, branch `feat/fleet-service`)

Phase 6a is built: an aircraft catalogue, buying an aircraft through a saga with the wallet, cabin
layout, assigning aircraft to the player's routes, and wear with Check A and Check D. Nothing has
been pushed or merged. The design is in [ADR 0011](../adr/0011-fleet-context.md) and every choice I
made is in [agent-fleet.md](agent-fleet.md) (decisions 1–23).

## Status

- `./gradlew build` passes. That includes `ArchitectureTest` for fleet-service and the updated
  gateway `ProxyControllerTest`.
- `./gradlew :services:fleet-service:integrationTest` passes, 7 of 7, against Testcontainers
  Postgres 16 and Kafka 4.4.0.
- fleet-service tests: 87 unit, application, web-slice and adapter tests, plus 7 integration
  tests:
  - **Domain (35):** ordering, the purchase saga, assigning, wear and checks, value objects.
  - **Application (23):** use cases against in-memory fakes:
    - order, then the debit request and its events;
    - debited, rejected, duplicate and foreign wallet answers;
    - payment timeout, then a late debit refunded once;
    - the catalogue with fit information for a route, with runway categories looked up once;
    - assign (aircraft lock, then a share lock on the route), out of range, unassign;
    - a closed route unassigns its aircraft, one per transaction;
    - the route copy is idempotent and keeps tombstones;
    - a check is paid, a check times out;
    - worn-out aircraft are unassigned, the game clock is cached.
  - **Adapters (29):** `ArchitectureTest`, `FleetControllerTest` (contract shape, every error
    code, 401), `ListenersTest` (wallet, route and world parsing; bad records sent to the
    dead-letter topic), `OutboxDomainEventPublisherTest` (every frozen event and every wallet
    command), `WorldRunwayCategoriesTest` (stub world with `runwayCategory`, token forwarded,
    cache, 404 vs 503).
  - **Integration (7):**
    - a paid purchase is delivered and its events published;
    - a rejected purchase is cancelled;
    - the route copy built from published `network.RouteOpened`, then fit, assign, a check paid
      through the wallet, and `network.RouteClosed` unassigning the aircraft (`route_closed`);
    - parallel check requests for one aircraft give at most one 202 and exactly one pending row;
    - timeout, then a late debit refunded once (`aircraft.refund`);
    - errors, ownership, and the route dead-letter topic;
    - all tables live in the `fleet` schema.

## Files changed

**New service `services/fleet-service`**
- `Dockerfile` (port 8087) and `build.gradle.kts`.
- `domain`: the `Aircraft` aggregate and its value objects, the 11 domain events and 13
  exceptions.
- `application/port/{in,out}` and `application/service`: the use cases.
- Adapters:
  - `adapter/in/web`: `FleetController`, DTOs, `ApiExceptionHandler`;
  - `adapter/in/messaging`: wallet, route and world listeners;
  - `adapter/in/scheduling`: `PaymentTimeoutJob`, `WornOutAircraftJob`;
  - `adapter/out/persistence`: JPA entities, repositories, adapters;
  - `adapter/out/messaging`: outbox publisher, payload records, inbox;
  - `adapter/out/world`: the runway category lookup against world-service.
- `config`: security, Kafka consumer and topics, use case wiring, scheduling, `FleetProperties`.
- `application.yml` (`-local`, `-docker`): port 8087, schema `fleet`, group `fleet-service`.
- Migrations: `V1__create_aircraft_replica_clock_outbox_inbox.sql` and
  `V2__create_and_seed_aircraft_models.sql`.

**Wiring:** `settings.gradle.kts`, root `build.gradle.kts` (see below), `docker-compose.yml`
(the `fleet-service` block, and the gateway's `depends_on`), gateway (`GatewayProperties`,
`WebClientConfig`, `ProxyController`, its three yml files, `ProxyControllerTest`), and one line in
the image matrix of `.github/workflows/ci.yml`. `.env.example` needed no change.

**Docs:**
- `docs/adr/0011-fleet-context.md` and `docs/decisions/agent-fleet.md`, plus this file.
- `ARCHITECTURE.md`, Fleet rows only:
  - section 3: the context table row and the Fleet terms in the ubiquitous language;
  - section 7: the topic bullet, 6 event-catalogue rows and 3 consumer rows;
  - roadmap row 6: 6a marked done.

## Key decisions (details in agent-fleet.md)

- **Game clock:** cached from `world.GameWorldStarted`, as home-view does. Wear and age are
  computed from real timestamps and that cache.
- **Runway categories:** fetched from world-service only inside a player's request (models with
  `routeId`, or assign), forwarding the caller's token. They are then stored on the route copy.
  A Kafka listener has no caller token, so the lookup cannot happen when the route event
  arrives.
- **Money:** every debit (purchase, Check A, Check D) is an `aircraft_money_request` child row.
- **One pending request per aircraft:** enforced under the aircraft row lock, with a partial
  unique index as backstop.
- **Payment timeout:** 10 minutes, for purchases and checks alike. A debit that arrives after the
  timeout gets one refund through `wallet.CreditRequested` (reason `aircraft.refund`).
- **Worn-out aircraft:** a job every minute unassigns aircraft at the take-off limit (reason
  `worn_out`).
- **Listeners:** three listeners with `idIsGroup = false`, so all of them are in group
  `fleet-service`.

## Contract questions (for the owner / Agent 3)

1. **Additive error codes not in the frozen list:**
   - `fleet.aircraft_assigned` 409: changing the cabin of an assigned aircraft;
   - `fleet.airports_unavailable` 503: world-service is down or sends no valid `runwayCategory`;
   - `request.invalid` 400: missing body fields, `weeklyRotations < 1`, check type other than
     `A`/`D`, malformed JSON.
2. **`GET /api/fleet/models?routeId=`** with an unknown, closed, foreign or malformed route
   returns `409 fleet.route_not_active`. It does not ignore the route.
3. **Malformed ids:** a malformed aircraft id gives `404 fleet.aircraft_not_found`, and a
   malformed model id gives `404 fleet.model_not_found`.
4. **World contract:** `runwayCategory` is read from `GET /api/world/airports/{iata}`, typed as
   an integer from 1 to 10. Until Agent 2's change is merged, any request that needs categories
   answers 503 `fleet.airports_unavailable`. That covers models with `routeId` and assign; the
   catalogue without `routeId`, purchase, cabin, unassign and checks are unaffected.
5. **New events v1, frozen as briefed:** `fleet.AircraftOrdered`, `AircraftDelivered`,
   `AircraftOrderCancelled`, `AircraftAssigned`, `AircraftUnassigned`, `MaintenanceCheckCompleted`.
   `CabinConfigured` and `MaintenanceCheckRejected` stay internal, so no other context sees a
   cabin change or a check rejected for lack of cash. Tell me if any other context needs them.

## What Agent 4 must watch when merging

- **Root `build.gradle.kts`:** I added `project(":services:fleet-service")` to `serviceModules`.
  This file was not in my owned list, but without the line the service gets no Boot plugin. Other
  agents adding services edit the same list, so expect a one-line conflict.
- **Shared files likely to conflict:** `settings.gradle.kts`, `docker-compose.yml` (new block
  before `gateway-service`, plus `fleet-service` in the gateway's `depends_on`), and the gateway:
  - `ProxyController` mapping list;
  - `WebClientConfig` route map;
  - `GatewayProperties` field and its getter/setter;
  - the three gateway yml files;
  - `ProxyControllerTest` (service loop, paths, new fleet test).

  `ci.yml` has one new matrix line. In `ARCHITECTURE.md`, my rows sit next to rows other agents
  may also add (sections 3 and 7, roadmap row 6).
- **Merge order:** fleet only becomes fully useful once Agent 2's world-service change
  (`runwayCategory`) is merged.
- **Section 9 of `ARCHITECTURE.md`:** its schema list mentions neither `network` nor `fleet`. I
  left it alone because the brief limited my edits to the Fleet rows; add both when merging.
- **Pre-existing quirk:** in home-view-service, `@KafkaListener(id = "...")` without
  `idIsGroup = false` makes the listener id its consumer group, not `home-view-service`. Fleet
  avoids this. Home-view's dead-letter topic names assume the configured group, so the mismatch
  is worth fixing there.
- **Port 8087:** fleet-service uses it in compose and in the gateway's default config; make sure
  no other new service takes 8087.
