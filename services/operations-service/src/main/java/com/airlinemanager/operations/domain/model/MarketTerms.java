package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/** What demand and reference fares of an airport pair depend on: the distance and both market sizes. */
public record MarketTerms(long distanceKm, MarketSize fromSize, MarketSize toSize) {

    public static final String INVALID = "operations.invalid_market_terms";

    public MarketTerms {
        Preconditions.require(distanceKm >= 0, INVALID, "distanceKm must not be negative");
        Preconditions.requireNonNull(fromSize, INVALID, "fromSize is required");
        Preconditions.requireNonNull(toSize, INVALID, "toSize is required");
    }
}
