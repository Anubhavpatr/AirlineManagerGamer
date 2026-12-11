package com.airlinemanager.fleet.domain.model;

import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.fleet.domain.exception.WeeklyHoursExceededException;

/**
 * One round trip of an aircraft on a route, in whole game minutes: {@code 2 × (flight + 1 h on the
 * ground)}, each flight rounded up to the minute (the brief's {@code 2 × (distanceKm / cruiseKmh + 1)}
 * hours). An aircraft flies at most {@value #WEEK_MINUTES} game minutes (168 h) a week.
 */
public record RoundTrip(long minutes) {

    public static final String INVALID = "fleet.invalid_round_trip";
    public static final long WEEK_MINUTES = 168 * 60;
    public static final long GROUND_MINUTES_PER_LEG = 60;

    public RoundTrip {
        Preconditions.require(minutes > 0, INVALID, "A round trip takes time");
    }

    public static RoundTrip of(long distanceKm, int cruiseKmh) {
        Preconditions.require(distanceKm >= 0, INVALID, "distanceKm must not be negative");
        Preconditions.require(cruiseKmh > 0, INVALID, "cruiseKmh must be positive");
        long flightMinutes = Math.ceilDiv(Math.multiplyExact(distanceKm, 60L), cruiseKmh);
        return new RoundTrip(2 * (flightMinutes + GROUND_MINUTES_PER_LEG));
    }

    /** As many rotations as fit into one week; 0 if not even one does. */
    public int maxWeeklyRotations() {
        return (int) (WEEK_MINUTES / minutes);
    }

    /** @throws WeeklyHoursExceededException if {@code weeklyRotations} is below 1 or does not fit a week */
    public void requireWeeklyBudget(int weeklyRotations) {
        if (weeklyRotations < 1) {
            throw new WeeklyHoursExceededException("At least one rotation a week is needed");
        }
        if (weeklyRotations > maxWeeklyRotations()) {
            throw new WeeklyHoursExceededException(weeklyRotations + " rotations of " + minutes
                    + " game minutes do not fit into 168 hours; at most " + maxWeeklyRotations());
        }
    }
}
