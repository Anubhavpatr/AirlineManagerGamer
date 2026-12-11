# Decisions log: Agent 2, phase 5b (Home routes projection in home-view-service)

Choices made under the standing approval ("Recommended" option chosen without asking).

| # | Question | Options | Chosen | Why |
|---|---|---|---|---|
| 1 | RouteClosed arriving before its RouteOpened | (a) tombstone of closed routes; a later RouteOpened for a closed route id is ignored (Recommended); (b) compare `event_at` only; (c) `closed` flag in `home_route` | (a) `home_route_closed(route_id PK, player_id, event_at)`, migration `V3` | (b) still needs the closed route stored somewhere, and a replayed or republished open with a later clock would revive the route. (c) puts dead rows in the table the brief specified. Network never reuses a route id, so "closed is final" matches its model. |
| 2 | RouteOpened after close but with a later `occurredAt` | (a) ignore: closed is final (Recommended); (b) re-open | (a) | A route id is opened once and closed once; anything else is a replay. |
| 3 | Order guard within an open route | ADR 0004 decision 1: older `occurredAt` ignored, equal applies | as stated | Same rule as player / wallet / world projections. |
| 4 | Lock | (a) advisory lock `home.route:<routeId>` after the inbox check (Recommended); (b) none, rely on partition order | (a) | ADR 0001; same shape as `Projector` (duplicates never take the lock). |
| 5 | Where routes are read | (a) new `GetHomeRoutesQuery` called by `HomeController` after the dashboard (Recommended); (b) put routes into `HomeDashboard` | (a) | Leaves `GetHomeDashboardService` and `HomeDashboard` untouched; same pattern as `GetGameTimeQuery`. Dashboard first keeps `404 home.not_ready` when routes exist but the dashboard row does not. |
| 6 | Route order in the response | (a) origin, destination, route id (Recommended); (b) by `event_at` | (a) | Stable across replays; `event_at` changes when an open is re-applied. |
| 7 | IATA column type | (a) `VARCHAR(3)` + `CHECK ~ '^[A-Z]{3}$'` (Recommended); (b) `CHAR(3)` | (a) | `CHAR` maps to `bpchar`, which Hibernate `ddl-auto: validate` rejects for a `String` field. |
| 8 | Validation of payload values | (a) value objects `Iata`, `Coordinates`, `RouteId` in home-view's domain; invalid → DLT (Recommended); (b) trust the producer | (a) | Value objects guard invariants (section 13); bad records are not retryable. |
| 9 | Topic constants | (a) new `NetworkEvents` class (Recommended); (b) add to `SourceEvents` | (a) | Same as `WorldEvents`; avoids merge conflicts in shared files. |
| 10 | Test fakes | (a) new `InMemoryHomeRouteRepository` file (Recommended); (b) extend `InMemoryFakes` | (a) | Avoids conflicts in `InMemoryFakes`; new integration test file for the same reason. |
| 11 | Declare `network.route.events.v1` in home-view | (a) no: only our DLT, like the other sources (Recommended); (b) yes | (a) | The producer owns its topic. network-service must declare it (compose disables auto-create). |
| 12 | `distanceKm` | (a) parse-ignore, not stored (Recommended); (b) store | (a) | Not part of the Home v1 `routes` shape. |
