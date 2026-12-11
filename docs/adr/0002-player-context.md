# ADR 0002: Player context (player-service)

- Status: accepted
- Date: 2026-12-11

## Purpose

The Player context owns the in-game persona of a user account: what the Home screen shows as the
player's name, avatar and rank stars. It is a Supporting context, a Customer of Identity.

## Ubiquitous language

- **Player**: the in-game persona of a user account. `playerId` = `userId`.
- **Display name**: the name shown in the game (3–50 characters). Starts as the username.
- **Avatar**: optional https image URL.
- **Rank**: player level shown as stars; every player starts at 1.

## Aggregates

`Player` (id, display name, avatar, rank, created/updated time). Small, one row; locked with
`PESSIMISTIC_WRITE` for every change (ADR 0001). Creation is serialised with an advisory lock on
the player id.

## Events

Published on `player.player.events.v1`, key `playerId`:

- `player.PlayerCreated` v1: `playerId`, `displayName`, `avatarUrl` (null), `rank`.
- `player.PlayerProfileUpdated` v1: `playerId`, `displayName`, `avatarUrl` (full new profile, so
  consumers can upsert; null avatar means removed). Not published when nothing changed.

Consumed: `identity.UserRegistered` v1 from `identity.user.events.v1`, consumer group
`player-service`. Each delivery is de-duplicated by `eventId` in the inbox; a second event for an
existing player is ignored. Unprocessable records go to `identity.user.events.v1.player-service.dlt`.

## API

- `GET /api/players/me`: the caller's profile (`404 player.not_found` for the moment between
  registration and player creation).
- `PUT /api/players/me/profile`: replace display name and avatar.

The player id comes only from the JWT `sub`. The service validates the token itself (HS256,
shared secret, issuer check) until the gateway does it in phase 4.

## Storage

Own PostgreSQL schema `player` (Flyway `spring.flyway.schemas=player`; JDBC URL
`currentSchema=player` so native queries such as the inbox insert hit this schema).

## Deferred

- **Airline** (name, logo, hub) stays in this context but is not built yet: a hub must be a real
  airport, and airport reference data arrives with world-service (phase 5).
- **`PlayerRankChanged`**: nothing earns rank yet. Add it with the first feature that does.
- **Event revision for order tolerance** (ARCHITECTURE.md section 6): not needed while events of
  one player arrive in order (same Kafka key, ordered relay). Adding a `revision` field later is
  additive.
