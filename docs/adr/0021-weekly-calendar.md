# ADR 0021: Weekly calendar of departures per aircraft

- Status: accepted
- Date: 2026-12-12
- Implements: section C of the round 6 brief (`docs/next/round-6-brief.md`, frozen).
- Builds on: [ADR 0011](0011-fleet-context.md) (fleet, round trip, weekly budget, wear),
  [ADR 0012](0012-runway-category-and-home-fleet.md) (Home fleet counts),
  [ADR 0019](0019-database-coordination-and-job-leases.md) (locks).
- Decision log: `docs/decisions/agent-calendar.md`.

## Context

Phase 6a stores, per assigned aircraft, only a route and a weekly rotation count. The reference
game shows each aircraft's week as a calendar and advises keeping its use above 90 %; a gap is time
on the ground that earns nothing (brief, "Sources"). Phase 7 (operations and revenue) will read the
supply from Fleet, so the week needs real departure times first. The source sets no slot size, no
departure rule and no overnight rule: those are ours.

## Decision

### Model

- The week has **10,080 game minutes** from Monday 00:00 (`RoundTrip.WEEK_MINUTES`).
- `WeeklySchedule` (domain value object, `domain.model.WeeklySchedule`) holds the aircraft's
  `RoundTrip` and its **departures**, a sorted list of minutes of the week `0..10079`. Each departure
  starts a block of `roundTripMinutes`, the 6a round trip `2 × (ceil(distanceKm × 60 / cruiseKmh) + 60)`,
  unchanged.
- Rules, checked in this order:
  1. at least one departure, every one a minute of the week, no null (`fleet.invalid_schedule`, 400);
  2. the 6a weekly budget, `departures ≤ floor(10,080 / roundTrip)` (`fleet.weekly_hours_exceeded`, 409);
  3. no overlap (`fleet.schedule_overlap`, 409).
- **Overlap, modulo the week.** With the departures sorted, the gap from each departure to the next
  one, and the gap from the last one to the first one of the next week (`first + 10,080 − last`),
  must each be at least `roundTripMinutes`. So the last block of Sunday may run into Monday, but not
  into Monday's first block. Blocks that touch do not overlap. A duplicate minute is two blocks that
  start together: an overlap.
- `Assignment` becomes `(routeId, schedule)`. **`weeklyRotations` is derived**: the number of
  departures. `roundTrip()`, `weeklyRotations()` and `weeklyMinutes()` stay, so the weekly budget,
  wear (`WearState`), `maxWeeklyRotations` in the model list, the views and the event payloads keep
  their 6a meaning. Wear uses the 6a formula: the times within the week do not change the hours
  flown per week.
- **Utilisation** = `weeklyRotations × roundTripMinutes / 10,080`. The domain gives it in basis
  points, floored (`utilisationBasisPoints()`, 10,000 = 100 %); the API returns it as a fraction
  0..1 with four decimals (changed at integration to match the brief's formula and ADR 0022). The UI marks 90 % and above green (brief, Agent 3).
- Still one route per aircraft per week (brief, "Out of scope").

### Aggregate methods

`Aircraft` changes only `assignTo` and adds `reschedule`; both build a `WeeklySchedule` and share one
private path (`applyAssignment`) with the 6a checks in the 6a order: in service, route active and
owned, range, runway, then the week, then worn out.

- `assignTo(route, weeklyRotations, …)`: `WeeklySchedule.backToBack(roundTrip, n)`, departures at
  `i × roundTrip` from minute 0.
- `reschedule(route, departures, …)`: `WeeklySchedule.of(roundTrip, departures)`.
- An identical assignment (same route, same departures) changes nothing and publishes nothing. Any
  other change, including new times on the same route with the same count, is a reassignment:
  `AircraftUnassigned` (`player`) then `AircraftAssigned`, 1 µs apart, exactly as a 6a rotation
  change. Home's `unassigned` count gets `+1, −1` and stays right; publishing only `AircraftAssigned`
  would drift it.

### Storage (V6)

- `scheduled_departure (aircraft_id, minute_of_week)`, primary key `(aircraft_id, minute_of_week)`,
  FK to `aircraft`, `CHECK (minute_of_week BETWEEN 0 AND 10079)`. Mapped as an `@ElementCollection`
  (`Set<Integer>`) of `AircraftJpaEntity`: saved with the aggregate, written only by a transaction
  that holds the aircraft row (`PESSIMISTIC_WRITE`). It needs no lock of its own (ADR 0019
  inventory).
- `aircraft.weekly_rotations` and `round_trip_minutes` stay, written as the derived count and the
  round trip, so the 6a CHECK constraints and any reader of the columns stay valid.
- Departures load lazily inside the locked transactions; the two unlocked reads (one aircraft, a
  player's fleet) fetch them through their entity graphs.
- **Back-fill.** V6 gives every assigned aircraft its `weekly_rotations` departures back to back from
  minute 0, at `i × step`, with `step` the domain's formula in SQL:
  `2 × ((distance_km × 60 + cruise_kmh − 1) / cruise_kmh + 60)`; integer `(a + b − 1) / b` equals
  `Math.ceilDiv` for the non-negative values involved. Distance from `route_replica`, speed from the
  aircraft's own model snapshot. Without a replica row it falls back to the stored
  `round_trip_minutes`, the same formula computed at assignment time. It always fits because 6a
  enforced `N × roundTrip ≤ 10,080`. `ScheduledDepartureMigrationTest` compares the result with
  `WeeklySchedule.backToBack(RoundTrip.of(…))`, and the SQL expression with `RoundTrip.of` over a grid
  of distances and speeds.
- **Rolling deploy.** A row assigned by a 6a instance after V6 ran has no departure rows. The
  persistence adapter restores it as the back-to-back week V6 would have written; the next save
  writes the rows.

### API

- `PUT /api/fleet/aircraft/{id}/schedule { routeId, departures: [minuteOfWeek] }` replaces the whole
  week in one transaction and returns the aircraft (200). `departures` must be present
  (`request.invalid`); its content is judged by the domain so the stable codes come back. Same fit
  checks and error codes as the assignment, plus `fleet.invalid_schedule` and `fleet.schedule_overlap`.
- `PUT …/assignment { routeId, weeklyRotations }` stays for older clients and places the rotations
  back to back from minute 0. Sending it for an aircraft whose week was edited by hand resets the
  week to back to back.
- `GET /api/fleet/aircraft` and `GET /api/fleet/aircraft/{id}` get three top-level fields:
  `departures` (sorted minutes, `[]` when unassigned), `roundTripMinutes` (`null` when unassigned),
  `utilisation` (fraction 0..1, four decimals, `0` when unassigned). `assignment` keeps
  `{ routeId, weeklyRotations }`.

### Locks

`ScheduleAircraftService` checks the aircraft and resolves the runway categories outside any
transaction (the lookup may be remote, R2), then calls `AircraftAssigner.reschedule`, the second
`@Transactional` method of the class that assigns. Both take the same locks in the same order:

1. the aircraft row, `PESSIMISTIC_WRITE`;
2. the route replica row, `FOR SHARE`.

So a reschedule and an assignment of one aircraft serialise on the row lock, and a route closure
cannot miss either (ADR 0011). No new lock site; the ADR 0019 inventory row for
`findByIdForUpdate` now also lists the departures.

### Event

`fleet.AircraftAssigned` v1 gets the field **`departures`** (sorted minutes of the week). ARCHITECTURE.md
section 7 allows an additive optional field within a version ("Consumers must ignore unknown
fields"), so it stays v1 on `fleet.aircraft.events.v1`. `weeklyRotations` is the number of
departures. No consumer changes: Home reads only the event type.

## Consequences

- Phase 7 can read real departure times per aircraft; the typical-week offer/demand chart and
  revenue remain phase 7.
- The rotation count cannot disagree with the calendar; it is derived.
- A hand-made week is lost if an old client re-sends `PUT …/assignment`. That is what the old
  client asks for, and the frontend of this round uses the schedule endpoint.
- Changing only the times publishes an unassign/assign pair. Consumers that count assignments see
  no net change; a consumer that wants "times changed" can compare `departures`.
- Not decided here: slot granularity on the server (the API accepts any minute; the UI snaps to
  15 minutes), several routes per aircraft in one week, and turnaround rules between flights.
