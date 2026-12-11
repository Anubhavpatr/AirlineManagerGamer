package com.airlinemanager.fleet.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * 1..10, from an airport's longest runway (the World context derives it). An aircraft model has a
 * category too: it can use an airport whose category is at least its own.
 */
public record RunwayCategory(int value) implements Comparable<RunwayCategory> {

    public static final String INVALID = "fleet.invalid_runway_category";
    public static final int MIN = 1;
    public static final int MAX = 10;

    public RunwayCategory {
        Preconditions.require(value >= MIN && value <= MAX, INVALID, "Runway category must be between 1 and 10");
    }

    public static RunwayCategory min(RunwayCategory a, RunwayCategory b) {
        return a.value <= b.value ? a : b;
    }

    /** {@code true} if an aircraft of category {@code needed} can use an airport of this category. */
    public boolean accepts(RunwayCategory needed) {
        return value >= needed.value;
    }

    @Override
    public int compareTo(RunwayCategory other) {
        return Integer.compare(value, other.value);
    }
}
