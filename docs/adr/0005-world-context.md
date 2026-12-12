# ADR 0005: World context (world-service): game clock and airports

> **Amendment (ADR 0014):** airports gain yearly passengers, a `country` table (name, continent) and
> derived traffic stars and tax per flight; `AirportResponse` gains `countryName`, `continent`,
> `annualPassengers`, `trafficStars`, `taxPerFlight` (additive); new `GET /api/world/continents`,
> `/continents/{code}/countries` and `/countries/{code}/airports`; the world grows to 250 airports (`V3`).

> **Amendment (ADR 0012):** airports also expose `runwayCategory` (1..10), derived from
> `runwayMeters` and not stored; `AirportResponse` gains it as an additive field.

- Status: accepted
- Date: 2026-12-11
- Changes: ADR 0004 "Consequences" (game time now comes from an event, not from a call at read time)

## Purpose

The World context (Supporting) owns what is the same for every player: the **game clock** and the
**airports** of the game world. Network (routes) and the Airline/Hub model will reference
airports by IATA code; the Home screen shows the clock.

## Ubiquitous language

- **Game world**: the one shared world all players play in. Id `main`.
- **Game time**: in-world time. Derived, never stored: `gameEpoch + (realNow - startedAt) × speed`.
- **Game epoch**: the game time shown when the clock started (default `2066-01-01T00:00:00Z`).
- **Game speed**: game seconds per real second, 1 to 86,400 (default 60: one real minute is one game
  hour). Configurable because the game may offer a real-time mode (1) and a fast mode.
- **Airport**: reference data identified by its **IATA code** (three letters A–Z), with name, city,
  country (ISO 3166-1 alpha-2), coordinates and the length of its longest runway in metres.

## Aggregates

- `GameWorld` (`AggregateRoot<GameWorldId>`): game epoch, real start instant, speed. The pure domain
  method `gameTimeAt(Instant realNow)` does the maths; before the start the clock stands at the
  epoch. Stored as one row of `game_world` (`CHECK (id = 'main')`).
- `Airport`: an entity of reference data, not an aggregate root: it changes only by migration and
  records no events. Value objects `Iata`, `CountryCode`, `Coordinates`.

## Starting the clock

`world-service` starts the world on start-up (`ApplicationRunner` in `adapter.in.startup`) from
`app.world.epoch` and `app.world.speed` (env `WORLD_EPOCH`, `WORLD_SPEED`). The use case takes a
transaction-scoped advisory lock (`world.start:main`) and creates the world only if it does not
exist, so many replicas and restarts start it exactly once (ADR 0001). **A started world keeps its
settings:** changing the configuration later has no effect on a running clock. Changing the speed
of a running world is a future use case (`GameWorldSpeedChanged`, which must re-anchor epoch and
start so game time does not jump).

## Airports

About 120 major airports on every continent are seeded by Flyway `V2` (reference data, no events).
Read-only: no create/update API. Corrections or new airports are new migrations. `runway_meters`
is approximate and will decide which aircraft categories can use an airport (hub choice).

## Events

Published on `world.world.events.v1`, key = world id (`main`):

- `world.GameWorldStarted` v1 (`GameWorldStartedPayloadV1`): `worldId`, `gameEpoch`, `startedAt`
  (ISO-8601 UTC strings), `speed` (int).

Consumes nothing yet (the `processed_event` table exists because the outbox library maps it).

## API (JWT required, like every other service)

- `GET /api/world/clock` → `{now, speed}` (same shape as the Home screen's `gameTime`; `now` in
  whole seconds). `503 world.not_started` only before the first start-up completed.
- `GET /api/world/airports[?q=]` → array ordered by IATA code. `q` matches name, city or IATA code,
  case-insensitive, literally (LIKE wildcards are escaped); at most 100 characters
  (`400 world.invalid_airport_search`). No paging while the list is ~100 rows.
- `GET /api/world/airports/{iata}` → one airport. Lower case is accepted. `400 world.invalid_iata`,
  `404 world.airport_not_found`.

## Home screen

`home-view-service` consumes `world.GameWorldStarted` (consumer group `home-view-service`, DLT
`world.world.events.v1.home-view-service.dlt`), caches epoch, start and speed in a one-row
`game_clock` table (migration `V2`), and computes `gameTime` at read time. This replaces ADR 0004's
plan of calling world-service at read time: no synchronous HTTP between services, and the Home
screen keeps working while world-service is down. Same inbox and order-tolerance rules as the other
projections (a `GameWorldStarted` that occurred before the cached one is ignored). `gameTime` is
`null` until the event has been projected.

## Storage

Own PostgreSQL schema `world` (`spring.flyway.schemas=world`, JDBC `currentSchema=world`), port 8085.

## Consequences

- Every consumer computes game time with the same formula from the event; the payload documents it.
- A new world (e.g. after wiping the dev database) publishes a new `GameWorldStarted` with a later
  `occurredAt`, which replaces the cached settings.
- Network and Airline will validate airport codes against this context through events or a port
  with an anti-corruption layer; they must not read the `world` schema.
