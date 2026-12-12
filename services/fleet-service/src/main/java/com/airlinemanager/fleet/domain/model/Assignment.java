package com.airlinemanager.fleet.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.util.List;

/**
 * The route an aircraft flies and when: its {@link WeeklySchedule} of departures (ADR 0021). The
 * weekly rotation count is derived, it is the number of departures.
 */
public record Assignment(RouteId routeId, WeeklySchedule schedule) {

    public static final String INVALID = "fleet.invalid_assignment";

    public Assignment {
        Preconditions.requireNonNull(routeId, INVALID, "routeId is required");
        Preconditions.requireNonNull(schedule, INVALID, "schedule is required");
    }

    public RoundTrip roundTrip() {
        return schedule.roundTrip();
    }

    /** Derived: the number of departures. */
    public int weeklyRotations() {
        return schedule.rotations();
    }

    /** Sorted minutes of the week. */
    public List<Integer> departures() {
        return schedule.departures();
    }

    /** Game minutes flown per game week. */
    public long weeklyMinutes() {
        return schedule.weeklyMinutes();
    }
}
