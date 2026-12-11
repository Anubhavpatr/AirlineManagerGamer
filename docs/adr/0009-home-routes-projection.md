# ADR 0009: Routes on the Home screen (home-view projection of network.route.events.v1)

- Status: accepted
- Date: 2026-12-11
- Changes: ADR 0004 (`routes` is no longer a placeholder; order tolerance extended with tombstones)

## Purpose

`GET /api/home/me` returns the player's active routes so the globe can draw them. The Network
context (network-service, phase 5b) publishes route events; `home-view-service` projects them.
The v1 response shape does not change: `routes` was already `[ { id, from, to, fromLat, fromLon,
toLat, toLon } ]` and was `[]` until now.

## Consumed contract

Topic `network.route.events.v1`, key `playerId`, `eventVersion` 1, consumer group
`home-view-service`, DLT `network.route.events.v1.home-view-service.dlt`:

- `network.RouteOpened` {`routeId`, `playerId`, `from`, `to`, `fromLat`, `fromLon`, `toLat`,
  `toLon`, `distanceKm`} → show the route (insert or replace). `distanceKm` is not kept.
- `network.RouteClosed` {`routeId`, `playerId`} → remove the route.
- Every other event type on the topic (`RouteOpeningRequested`, `RouteOpeningCancelled`, future
  ones) is ignored: only an active route is on the globe.

Our own payload records (`RouteEventsListener.RouteOpenedV1` / `RouteClosedV1`) ignore unknown
fields. A missing coordinate, a malformed UUID, an IATA code that is not three upper-case
letters or a coordinate out of range is not retryable and goes to the DLT.

## Decisions

1. **One row per open route.** `home_route(route_id PK, player_id, from_iata, to_iata, from_lat,
   from_lon, to_lat, to_lon, event_at)`, indexed on `player_id`. It is separate from
   `home_dashboard` and has no foreign key to it: route events can be projected before the
   player's dashboard row exists.
2. **Same order tolerance as ADR 0004.** `event_at` is the `occurredAt` of the last applied
   event of the route; an event that occurred earlier is ignored. Equal times apply.
3. **Closing is final: tombstones.** A `RouteClosed` deletes the `home_route` row and writes
   `home_route_closed(route_id PK, player_id, event_at)`. Once a route id is closed, every
   `RouteOpened` for it is ignored, whatever its `occurredAt`. This covers a `RouteClosed` that
   arrives before its `RouteOpened` (it is recorded although the route was never seen) and a
   `RouteOpened` that is replayed or republished with a new `eventId` after the close, which the
   inbox cannot catch. Considered: comparing `event_at` only (needs the closed row anyway, so it
   is a tombstone in all but name, and a replayed open with a later clock would revive the
   route); a `closed` flag in `home_route` (keeps the table the brief specified free of dead
   rows). Tombstones are one small row per closed route and are kept; prune them if they ever
   matter. Network never reuses a route id (a re-opened pair is a new route), so "closed is
   final" matches its model.
4. **Lock per route.** After the inbox check, each handler takes a transaction-scoped advisory
   lock on `home.route:<routeId>` (ADR 0001), so a redelivery overlapping a rebalance cannot
   interleave with the first delivery. Events of one player already share a partition.
5. **Read path.** A separate `GetHomeRoutesQuery` is called by `HomeController` after
   `GetHomeDashboardQuery`, like `GetGameTimeQuery`. The dashboard is read first, so a player
   without a dashboard row still gets `404 home.not_ready` even if routes are projected. Routes are
   ordered by origin, destination and route id, so the list is stable across replays.

## Consequences

- Nothing on Home changes for players without routes: `routes` stays `[]`.
- `network-service` must declare `network.route.events.v1` (docker-compose sets
  `auto.create.topics.enable=false`); until it exists the listener waits without failing.
- The Network context owns route ids, IATA codes and coordinates; home-view only checks their
  format. If `RouteOpened` ever changes shape it needs a new `eventVersion` (section 7).
