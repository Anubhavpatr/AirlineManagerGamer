package com.airlinemanager.network.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * How large an airport's passenger market is, 1..10, as World derives it from yearly passengers
 * (ADR 0023). Network only carries it: it is stored on a route when the route is requested and
 * published on {@code network.RouteOpened} for Operations.
 */
public record MarketSize(int value) {

    public static final String INVALID = "network.invalid_market_size";
    public static final int MIN = 1;
    public static final int MAX = 10;

    public MarketSize {
        Preconditions.require(value >= MIN && value <= MAX, INVALID,
                "Market size must be " + MIN + ".." + MAX + ", was " + value);
    }

    /** {@code null} stays {@code null} (a size World did not send). */
    public static MarketSize ofNullable(Integer value) {
        return value == null ? null : new MarketSize(value);
    }
}
