# ADR 0012: Runway category on airports, and the Fleet counters on the Home screen

- Status: accepted
- Date: 2026-12-11
- Changes: ADR 0005 (`AirportResponse` gains `runwayCategory`, additive), ADR 0004 and
  ARCHITECTURE.md section 6 (Home response v1 gains `fleet`, additive)
- Related: ADR 0011 (fleet-service, phase 6a), which owns the producer side of
  `fleet.aircraft.events.v1` and the fit rule that uses `runwayCategory`

## Purpose

Phase 6a (fleet-service) needs two things outside the Fleet context:

1. World must say which aircraft an airport can take. Fleet's fit rule is
   `model.category <= min(origin.runwayCategory, destination.runwayCategory)`.
2. The Home screen's **Fleet** button shows how many aircraft the player has and how many are on
   no route.

Both contracts were frozen before the agents started; this ADR records how they are implemented.

## Part 1: World, `RunwayCategory`

- Value object `RunwayCategory(int value)` in `world.domain.model`, `1..10`, error code
  `world.invalid_runway_category`. `RunwayCategory.forRunwayMeters(m)` returns the highest category
  whose threshold `m` meets; `Airport.runwayCategory()` derives it from `runwayMeters`.
- Thresholds (longest runway at least): 1: 0 m, 2: 1,000 m, 3: 1,300 m, 4: 1,600 m, 5: 1,900 m,
  6: 2,200 m, 7: 2,500 m, 8: 2,800 m, 9: 3,100 m, 10: 3,400 m. **Exactly the brief's table**,
  strictly monotonic (a test checks it). Considered: tuning them (rejected: the table is part of
  the frozen contract Fleet and the frontend code against; a change needs a new ADR and has to keep
  the thresholds monotonic).
- **Derived, not stored.** No migration, no column. Considered: a `runway_category` column
  (rejected: it can drift from `runway_meters`, and changing thresholds would need a data
  migration).
- **HTTP contract, additive:** `GET /api/world/airports` and `GET /api/world/airports/{iata}`
  return `runwayCategory` (int 1..10) next to `runwayMeters`. Consumers ignore unknown fields, so
  this is not a new version. No event changes (`GameWorldStarted` carries no airports).

## Part 2: home-view, `home_fleet`

### Consumed contract

Topic `fleet.aircraft.events.v1`, key `playerId`, `eventVersion` 1, consumer group
`home-view-service`, DLT `fleet.aircraft.events.v1.home-view-service.dlt` (declared by
home-view like its other DLTs; the topic itself is declared by fleet-service):

| Event | Payload read (others ignored) | Effect |
|---|---|---|
| `fleet.AircraftDelivered` | `aircraftId`, `playerId` | `aircraft + 1`, `unassigned + 1` |
| `fleet.AircraftAssigned` | `aircraftId`, `playerId` | `unassigned - 1` |
| `fleet.AircraftUnassigned` | `aircraftId`, `playerId` | `unassigned + 1` |
| any other type (`AircraftOrdered`, `AircraftOrderCancelled`, `MaintenanceCheckCompleted`, future) | – | ignored |

A reassign is published as `AircraftUnassigned` (old route) then `AircraftAssigned` (new route),
which nets to zero. Our own payload record (`FleetEventsListener.AircraftEventV1`) ignores
unknown fields. A missing or malformed `playerId` / `aircraftId`, malformed JSON or an
`eventVersion` other than 1 is not retryable and goes to the DLT.

### Decisions

1. **Table.** `home_fleet(player_id PK, aircraft_count, unassigned_count, event_at)`, migration
   `V4__create_home_fleet.sql`, with `CHECK`s `aircraft_count >= 0`, `unassigned_count >= 0`,
   `unassigned_count <= aircraft_count`. No foreign key to `home_dashboard` (fleet events may
   arrive first). The row is created by the player's first handled fleet event.
2. **Once per `eventId` (inbox).** Counters change by deltas, so they are not idempotent by
   themselves: the inbox check (`processed_event`) runs first in the same transaction, and a
   duplicate changes nothing and takes no lock.
3. **Order guard, kept consistent with the other Home projections.** `event_at` is the
   `occurredAt` of the last applied fleet event of the player; an event that occurred *earlier*
   is ignored as stale (equal times apply, so an Unassigned/Assigned pair of a reassign with the
   same timestamp both count). This is the rule of ADR 0004 decision 1 and ADR 0009 decision 2;
   the brief asked to follow the routes projection here. Events of one player share a partition
   (key `playerId`), so in normal operation nothing is stale. **Known trade-off:** for counters
   a dropped stale event is lost for good (unlike a last-writer-wins section); if fleet-service
   ever publishes events of one player out of `occurredAt` order (for example two transactions
   on two aircraft of the same player committing in the opposite order of their timestamps),
   the count drifts until a later correction. If that is observed, drop the guard for this
   projection (inbox-once alone is enough when the key guarantees order) in a follow-up ADR.
   **Amended at integration (2026-12-12): the guard is dropped.** Fleet-service writes one
   player's aircraft from concurrent transactions (player requests, the wallet listener, the
   worn-out and payment-timeout jobs, route-closure unassigns), and the outbox relay publishes
   rows as they commit. Out-of-order `occurredAt` across aircraft is therefore expected, not
   exceptional. Every fleet delta now counts exactly once (inbox), and `event_at` keeps the
   latest `occurredAt` seen. One aircraft's own events still arrive in order (same key, outbox order;
   a reassign's Unassigned is 1 µs before its Assigned, ADR 0011).
4. **Clamp, never negative.** A delta that would break `0 <= unassigned <= aircraft` is clamped
   to the range and the event is still recorded as applied (its `event_at` is kept); the listener
   logs a `WARN` with event id, aircraft id and player. This covers an `AircraftAssigned` seen
   without its `AircraftDelivered` (for example a history that started before this projection).
   Considered: reject to the DLT (rejected: the event is valid for Fleet, and a stuck partition
   would block every later fleet event of the player). The upper clamp (`unassigned <=
   aircraft`) goes beyond the brief's "never below 0" but keeps the same invariant the table
   checks.
5. **Lock per player.** After the inbox check, an advisory lock on `home.fleet:<playerId>`
   (ADR 0001), as the route projection does per route.
6. **Read path.** A separate `GetHomeFleetQuery` is called by `HomeController` after
   `GetHomeDashboardQuery` (like `GetHomeRoutesQuery`), so `404 home.not_ready` still wins when
   only fleet counters exist. `HomeDashboard` and `GetHomeDashboardService` are unchanged.
7. **`routes[].aircraft` is not added in 6a.** It would need a per-route replica of assignments;
   left for 6b.

### Home response v1, amended (additive)

```json
"fleet": { "aircraft": 3, "unassigned": 1 }
```

`fleet` is `null` until the first handled fleet event of the player, and then always an object
with exactly these two integers. Every other field of the v1 contract is unchanged. Clients ignore
unknown fields, so this is not a new version.

## Consequences

- World's airport responses are one field larger; nothing else changes for existing clients.
- Home shows `fleet: null` for every player until fleet-service publishes; once it does, counts
  appear within the usual projection lag (< 1 s).
- `home_fleet` is not a source of truth: authoritative fleet data comes from `GET /api/fleet/aircraft`.
- If `fleet.AircraftDelivered`, `AircraftAssigned` or `AircraftUnassigned` change shape, they need
  a new `eventVersion` (section 7); this consumer sends unknown versions to its DLT.
