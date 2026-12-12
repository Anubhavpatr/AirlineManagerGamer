package com.airlinemanager.world.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * How large an airport's passenger market is, from 1 to 10, derived from its yearly passengers by a
 * {@link MarketSizeRule}. Never stored. Operations sizes route demand with it (ADR 0023).
 */
public record MarketSize(int value) {

    public static final String INVALID = "world.invalid_market_size";
    public static final int MIN = 1;
    public static final int MAX = 10;

    public MarketSize {
        Preconditions.require(value >= MIN && value <= MAX, INVALID,
                "Market size must be between " + MIN + " and " + MAX + ", was " + value);
    }
}
