# Decision log: Agent 2, weekly calendar (round 6, phase 6b)

Branch `feature/fleet-calendar`. Contract: `docs/next/round-6-brief.md` section C. ADR 0021.
Every question was answered with the recommended option, without asking.

## Plan

### Data model

- `WeeklySchedule` (domain value object, own file): `roundTrip` (a `RoundTrip`) and `departures`, a
  sorted, immutable list of minutes of the week `0..10079`. It is the single owner of the calendar
  rules: at least one departure, every minute in range, the 6a weekly budget, no overlap modulo
  10,080 (including the block that wraps from Sunday into Monday), utilisation.
- `Assignment` becomes `(routeId, schedule)`. `roundTrip()`, `weeklyRotations()` (= number of
  departures) and `weeklyMinutes()` stay as methods, so `WearState`, the views, the payloads and
  `maxWeeklyRotations` keep working unchanged. Rotations are derived; nobody can set them apart from
  the departures any more.
- Storage: `V6__scheduled_departure.sql`, child table `scheduled_departure (aircraft_id,
  minute_of_week)`, primary key `(aircraft_id, minute_of_week)`, FK to `aircraft`. Mapped as an
  `@ElementCollection` of `AircraftJpaEntity`, so it is saved with the aggregate and only ever written
  while the transaction holds the aircraft row (`PESSIMISTIC_WRITE`). `aircraft.weekly_rotations` and
  `round_trip_minutes` stay (written as the derived count and the round trip), so the 6a CHECK
  constraints and any reader of those columns stay correct.

### Lock order (unchanged from 6a)

1. aircraft row, `PESSIMISTIC_WRITE` (`findByIdForUpdate`);
2. route replica row, `FOR SHARE` (`findByIdForShare`).

The reschedule is a second method of `AircraftAssigner`, so it takes exactly the same locks in the
same order as the assignment. The departure rows need no lock of their own: they are only read or
written by a transaction that holds their parent row.

## Decisions

1. **`departures` in `fleet.AircraftAssigned` v1: yes.** ARCHITECTURE.md section 7 "Event
   versioning": "Additive changes (new optional field) keep the version. Consumers must ignore
   unknown fields." So the payload gets `departures` (sorted minutes of the week), still v1. Only the
   `AircraftAssigned` row of the catalogue is edited.
2. **A schedule change publishes what a rotation change publishes today**: `AircraftUnassigned`
   (`player`) then `AircraftAssigned`, 1 µs apart. Home counts `unassigned +1, -1`, so it stays
   right. Publishing only `AircraftAssigned` would drift Home's `unassigned` by -1 per change.
   An identical schedule (same route, same departures) changes nothing and publishes nothing.
3. **Check order of a schedule** (the same fit checks as an assignment, then the calendar):
   in service, route active and owned, range, runway, then `fleet.invalid_schedule` (empty, a minute
   outside `0..10079`, a null), then the 6a weekly budget (`fleet.weekly_hours_exceeded`, more
   informative than an overlap when there are simply too many blocks), then
   `fleet.schedule_overlap`, then worn out. A duplicate minute is two blocks that start together,
   so it is an overlap.
4. **Overlap rule**: sort the departures; each gap to the next departure, and the wrap gap
   `first + 10,080 - last`, must be at least `roundTripMinutes`. With one departure the wrap gap is
   10,080, so a round trip longer than a week fails (but the budget check catches that first).
   Blocks that touch (gap exactly `roundTripMinutes`) do not overlap.
5. **Utilisation** in the domain is an exact fraction; `WeeklySchedule.utilisationBasisPoints()`
   gives `floor(rotations × roundTrip × 10,000 / 10,080)`. The API returns `utilisation` as a
   percentage with two decimals (`97.22`), `0` when unassigned.
6. **API shape.** `GET /api/fleet/aircraft[/{id}]` gets three top-level fields, as the brief names
   them: `departures` (`[]` when unassigned), `roundTripMinutes` (`null` when unassigned) and
   `utilisation`. `assignment` keeps `{ routeId, weeklyRotations }`. The new fields are added at the
   end of the response record to keep the merge with Agent 1 (`deliveryDueAt`) small.
7. **`PUT /api/fleet/aircraft/{id}/schedule { routeId, departures }`** returns the aircraft (200),
   like `PUT …/assignment`. `departures` must be present (`request.invalid` otherwise); its content is
   judged by the domain so the stable codes come back. Errors: `fleet.invalid_schedule` 400,
   `fleet.schedule_overlap` 409, the rest as for assignment.
8. **The old assignment** places `N` rotations back to back from minute 0 (`i × roundTrip`).
   Re-sending the same `{ routeId, weeklyRotations }` for an aircraft whose calendar was edited by
   hand is a change (the departures differ), so it resets the week to back to back. That is what the
   old client asked for.
9. **Back-fill in V6**: for every aircraft with a route, `weekly_rotations` departures at
   `i × step`, where `step` is the domain's formula in SQL,
   `2 × (ceil(distance_km × 60 / cruise_kmh) + 60)`, with `ceil` as integer `(a + b - 1) / b`
   (all values are non-negative, so it equals `Math.ceilDiv`). Distance from `route_replica`,
   cruise speed from the aircraft's model snapshot. If the replica row is somehow missing, fall back
   to the stored `round_trip_minutes`, which is that same formula computed at assignment time.
   It always fits: 6a enforced `N × roundTrip <= 10,080`.
10. **Rolling deploy fallback**: an assigned row with no departure rows (written by a 6a instance
    still running after V6) is restored as back to back from minute 0, which is exactly what V6
    would have back-filled. The next save writes the rows.
11. **Fetching**: departures are `LAZY` and added to the two existing entity graphs (single aircraft
    without a lock, and the player's list) so reads outside a transaction work. The locked loads
    read them inside their transaction. One set plus one bag is allowed by Hibernate.
12. **ADR 0019 inventory rows for both fleet agents.** At the start `docs/decisions/agent-delivery.md`
    was not on `feature/fleet-delivery-sale`, so the first rows followed the brief. Before finishing it
    had appeared (its D2 table lists Agent 1's lock sites), and the rows now use its names:
    `findDeliveryDueForUpdateSkipLocked` (`FOR UPDATE SKIP LOCKED`, `ix_aircraft_delivery_due`),
    `SellAircraftService.sell` under `findByIdForUpdate` (`ux_money_request_sale` backstop), and the
    `fleet.delivery` lease of `DeliveryJob` / `DeliveryService.deliverDueBatch`. Plus one row for the
    calendar (no new lock: the assignment's row lock now also covers `scheduled_departure`), and one
    `DeliveryJob` row in the jobs table.
13. **Integration tests**: the V6 back-fill test is its own class (`ScheduledDepartureMigrationTest`),
    plain Postgres container plus the Flyway API: migrate to V4, seed 6a rows, migrate to the latest.
    Migrating to V4 rather than V5 keeps it valid before and after Agent 1's V5 is merged. The
    concurrency test (reschedule and assignment on one aircraft) goes into
    `FleetServiceIntegrationTest`, which has the HTTP and Kafka helpers. Not run here (no Docker).
