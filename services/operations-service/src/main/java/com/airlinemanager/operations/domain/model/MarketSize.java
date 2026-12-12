package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * An airport's market size, 1..10, derived by the World context from yearly passengers. Events from
 * before round 7 carry none: {@link #DEFAULT} (5) stands in.
 */
public record MarketSize(int value) {

    public static final String INVALID = "operations.invalid_market_size";
    public static final MarketSize DEFAULT = new MarketSize(5);

    public MarketSize {
        Preconditions.require(value >= 1 && value <= 10, INVALID, "A market size is 1 to 10, got " + value);
    }

    /** {@code null} (field missing) means {@link #DEFAULT}. */
    public static MarketSize orDefault(Integer value) {
        return value == null ? DEFAULT : new MarketSize(value);
    }
}
