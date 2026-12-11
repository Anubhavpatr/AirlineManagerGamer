package com.airlinemanager.world.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * How demanding an aircraft an airport can take, from 1 (any strip) to 10 (the longest runways).
 * Derived from the longest runway, never stored. Category N needs at least
 * {@code MIN_METERS[N - 1]} metres; the thresholds are monotonic, in steps of 300 m above 1,000 m
 * (ADR 0012). Fleet compares an aircraft model's category with it.
 */
public record RunwayCategory(int value) {

    public static final String INVALID = "world.invalid_runway_category";
    public static final int MIN = 1;
    public static final int MAX = 10;

    private static final int[] MIN_METERS = {0, 1000, 1300, 1600, 1900, 2200, 2500, 2800, 3100, 3400};

    public RunwayCategory {
        Preconditions.require(value >= MIN && value <= MAX, INVALID,
                "Runway category must be between " + MIN + " and " + MAX + ", was " + value);
    }

    /** The highest category whose threshold the runway meets. */
    public static RunwayCategory forRunwayMeters(int runwayMeters) {
        Preconditions.require(runwayMeters >= 0, INVALID, "runwayMeters must not be negative");
        int category = MIN;
        for (int n = MAX; n >= MIN; n--) {
            if (runwayMeters >= MIN_METERS[n - 1]) {
                category = n;
                break;
            }
        }
        return new RunwayCategory(category);
    }

    /** The shortest longest-runway, in metres, that gives this category. */
    public int minimumRunwayMeters() {
        return MIN_METERS[value - 1];
    }
}
