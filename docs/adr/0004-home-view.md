# ADR 0004: Home view (home-view-service), gateway JWT and the Home page skeleton

> **Amendment (ADR 0014):** the v1 response gains `hubs: [ { hubId, iata, latitude, longitude } ]`
> (additive, `[]` until the player's first `network.HubOpened`), projected from `network.hub.events.v1`
> into `home_hub`.

> **Amendment (ADR 0012):** the v1 response gains `fleet: { aircraft, unassigned }` (additive,
> `null` until the player's first fleet event), projected from `fleet.aircraft.events.v1` into `home_fleet`.

> **Update (ADR 0009):** `routes` is now projected from `network.route.events.v1` into `home_route`;
> closed routes leave a tombstone so a late `RouteOpened` cannot bring them back.

- Status: accepted
- Date: 2026-12-11

## Purpose

`GET /api/home/me` returns everything the Home screen needs in one call. `home-view-service` is a
query service (CQRS read model). It owns no aggregate and publishes no events. It projects the
Player and Wallet contexts' events into one row per player.

## Decisions

1. **Order tolerance by event time, not version.** ARCHITECTURE.md section 6 first asked for an
   aggregate version per source. Our aggregates have no version (ADR 0001: pessimistic locking,
   no `@Version`), so the projection stores the `occurredAt` of the last applied event per source
   (`player_event_at`, `wallet_event_at`) and ignores an event that occurred earlier.
   Same-aggregate events already arrive in order (same Kafka key), so this only guards against
   replays and redeliveries. Two events with exactly the same `occurredAt` both apply, in arrival
   order. If a context ever needs strict ordering, it adds a sequence number to its payload (an
   additive change, section 7).
2. **The response shape is fixed from day one (v1).** Sections without a source context yet are
   `airline: null`, `gameTime: null`, `routes: []`, badges `0`. `player` / `wallet` are `null`
   until their first event. Columns for future sections come in later migrations.
3. **Not ready is a 404 with a code.** Until the first event creates the row, the API answers
   `404 home.not_ready`. The frontend retries for about 10 s, also while a section is still null.
4. **Per-player advisory lock.** Player and wallet events for one player are consumed in
   parallel and the first of them creates the row. Each handler takes a transaction-scoped
   advisory lock on `home.dashboard:<playerId>`, so the second waits instead of failing on the
   primary key. Inbox check first, so duplicates never take the lock.
5. **Gateway validates JWTs.** The gateway is a WebFlux resource server (HS256, issuer check).
   `/api/auth/**` and `/actuator/health/**` are open, other `/api/**` routes need a valid token,
   everything else is denied. It replaces any client-sent `X-Player-Id` with the token's `sub`.
   Services keep validating the token themselves and do not read `X-Player-Id` yet.
6. **Frontend skeleton.** Feature-sliced (`app`, `shared`, `features/auth`, `features/home`),
   token in `sessionStorage`, one hook feeding props-only widgets. Buttons for contexts that do
   not exist yet are disabled ("Coming soon"). The visual design is our own.

## Consequences

- Adding a context to the Home screen means: a migration adding its columns and an
  `*_event_at` column, a listener, a use case, and filling the placeholder in the response.
- `gameTime` will come from `world-service` at read time (phase 5), not from events.
