package com.airlinemanager.world.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * How busy an airport is, from 1 to 5 stars, derived from its yearly passengers by a
 * {@link TrafficStarsRule}. Never stored (ADR 0014).
 */
public record TrafficStars(int value) {

    public static final String INVALID = "world.invalid_traffic_stars";
    public static final int MIN = 1;
    public static final int MAX = 5;

    public TrafficStars {
        Preconditions.require(value >= MIN && value <= MAX, INVALID,
                "Traffic stars must be between " + MIN + " and " + MAX + ", was " + value);
    }
}
