package com.airlinemanager.fleet.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/** The route an aircraft flies and how often: {@code weeklyRotations} round trips of {@code roundTrip} a week. */
public record Assignment(RouteId routeId, int weeklyRotations, RoundTrip roundTrip) {

    public static final String INVALID = "fleet.invalid_assignment";

    public Assignment {
        Preconditions.requireNonNull(routeId, INVALID, "routeId is required");
        Preconditions.requireNonNull(roundTrip, INVALID, "roundTrip is required");
        Preconditions.require(weeklyRotations >= 1, INVALID, "At least one rotation a week");
        Preconditions.require(weeklyRotations * roundTrip.minutes() <= RoundTrip.WEEK_MINUTES, INVALID,
                "Rotations must fit into one week");
    }

    /** Game minutes flown per game week. */
    public long weeklyMinutes() {
        return weeklyRotations * roundTrip.minutes();
    }
}
