# DONE: weekly calendar (round 6, Agent 2)

Branch `feature/fleet-calendar`, not pushed. Contract: `docs/next/round-6-brief.md` section C.
ADR: `docs/adr/0021-weekly-calendar.md`. Decisions: `docs/decisions/agent-calendar.md`.

**Not verified locally** against Postgres or Kafka: no Docker was run, as instructed. The
Testcontainers tests are written and compile; CI has to run them.

## What was built

- **Domain.**
  - `WeeklySchedule` (own file, `domain.model`): 10,080-minute week, departures as sorted minutes
    `0..10079`, blocks of `roundTripMinutes`. Overlap is checked modulo the week, including the
    Sunday-to-Monday wrap. At least one departure. Utilisation in basis points.
  - `backToBack(roundTrip, n)` for the old assignment and the back-fill.
  - New errors: `fleet.invalid_schedule` (400) and `fleet.schedule_overlap` (409). The 6a weekly
    budget (`fleet.weekly_hours_exceeded`) is checked before overlap.
- **Aggregate.**
  - `Assignment` is now `(routeId, schedule)`, and `weeklyRotations()` is derived from the number of
    departures. `roundTrip()` and `weeklyMinutes()` keep their 6a meaning, so the weekly budget,
    wear, `maxWeeklyRotations` and every consumer are unchanged.
  - `Aircraft`: `assignTo` now delegates to `WeeklySchedule.backToBack`, and the new `reschedule`
    uses `WeeklySchedule.of`. Both share one private path with the 6a checks in the 6a order.
    Nothing else in `Aircraft` was touched.
- **Persistence.**
  - `V6__scheduled_departure.sql`: child table with PK `(aircraft_id, minute_of_week)`, an FK and a
    range CHECK.
  - Back-fill: every assigned aircraft gets `N` departures at `i × roundTrip`, using the domain
    formula in SQL. If the replica row is missing, it falls back to the stored `round_trip_minutes`.
  - `@ElementCollection` on `AircraftJpaEntity`, saved with the aggregate under its
    `PESSIMISTIC_WRITE` lock and fetched by the existing entity graphs.
  - Rolling-deploy fallback: an assigned row with no departures is restored back to back.
- **Application.** `ScheduleAircraftUseCase` / `ScheduleAircraftCommand` / `ScheduleAircraftService`
  check the aircraft and the route outside any transaction (R2). `AircraftAssigner.reschedule` takes
  the same locks in the same order as `assign`: the aircraft row, then the replica `FOR SHARE`.
- **API.**
  - `PUT /api/fleet/aircraft/{id}/schedule { routeId, departures }` returns the aircraft.
  - `PUT …/assignment` still works and places the rotations back to back from minute 0.
  - `GET` (list and single) gets the top-level fields `departures`, `roundTripMinutes` and
    `utilisation` (percent, two decimals).
- **Event.** `fleet.AircraftAssigned` v1 gets the additive `departures` field. Section 7 allows an
  additive optional field in v1. A change on the same route publishes `AircraftUnassigned` (`player`)
  and then `AircraftAssigned`, as a 6a rotation change does.
- **Docs.**
  - ADR 0021.
  - ADR 0019: a `DeliveryJob` row in the jobs table, and inventory rows for the calendar and for
    Agent 1's delivery claim, sale and lease. The names come from Agent 1's
    `agent-delivery.md` D2.
  - ARCHITECTURE.md: only the `fleet.AircraftAssigned` catalogue row changed.

## Checks run here

`./gradlew :services:fleet-service:build` passes: unit, web-slice and ArchUnit tests, including
`ArchitectureTest`, `NoRemoteCallInTransactionRulesTest` and `CoordinationSourceRulesTest`. New
suites, all green:

| suite | tests |
|---|---|
| `WeeklyScheduleTest` (overlap incl. wrap-around, invalid, budget, utilisation, back to back) | 12 |
| `AircraftScheduleTest` (reschedule, derived rotations, events, checks order, wear independent of times) | 8 |
| `ScheduleAircraftUseCaseTest` (fakes: locks, reschedule events, assignment compatibility, no change, refusal) | 6 |
| `FleetControllerTest` (+ schedule endpoint, error codes, new GET fields) | 12 |

## Needs CI (Docker)

- `ScheduledDepartureMigrationTest` (new): migrates to V4, seeds 6a aircraft (several distances
  and speeds, a full week, one without a replica row, unassigned ones), then migrates to the latest
  version. It compares each aircraft's rows with `WeeklySchedule.backToBack(RoundTrip.of(…))`, checks
  the SQL round trip against `RoundTrip.of` over a grid, and checks the table's PK, FK and range
  check. It seeds at V4, so it also covers Agent 1's V5 on top (V5 is compatible with the seed rows;
  checked against their branch).
- `FleetServiceIntegrationTest.aRescheduleAndAnAssignmentOfOneAircraftSerialiseOnTheRowLock` (new):
  - The schedule API, end to end.
  - A held aircraft row lock makes a reschedule wait. It completes once the lock is released.
  - Five rounds of racing a reschedule against an assignment: every request returns 200, the stored
    week is one of the two whole weeks, `weekly_rotations` equals the number of rows, and the last
    `AircraftAssigned` in the outbox carries the same departures.
  - The outbox stream for the aircraft is `Assigned`, then pairs of `Unassigned`, `Assigned`.

## Contract deviations

None. Choices where the brief left room, with the reasons, are in `agent-calendar.md`:
- the new `GET` fields are top-level (the brief names them, not their place);
- `utilisation` is a percentage with two decimals;
- a duplicate minute is reported as an overlap;
- the budget error comes before the overlap error.

## Merge notes (for Agent 4)

`git merge-tree` with `feature/fleet-delivery-sale` shows five small conflicts. In each, both sides
append something, so keep both:

- `AircraftView`: Agent 1's `deliveryDueAt`, plus `departures`, `roundTripMinutes` and
  `utilisationBasisPoints`.
- `AircraftResponse`.
- `ApiExceptionHandler`: map entries.
- `UseCaseConfig`: beans.
- `AircraftSpringDataRepository`: keep both sides' queries, with the entity graphs fetching
  `{"requests", "departures"}`.

`Aircraft.java` merges cleanly. After the merge, the `AircraftView` constructor calls in
`FleetControllerTest` need both agents' new arguments. Agent 1's integration helper that waits for
`IN_SERVICE` also covers the new calendar test, which uses `awaitStatus(…, "IN_SERVICE")`.
