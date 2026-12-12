package com.airlinemanager.world.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/** How many passengers an airport handles per year, in whole passengers (ADR 0014). */
public record AnnualPassengers(long value) {

    public static final String INVALID = "world.invalid_annual_passengers";
    public static final long MAX = 1_000_000_000L;

    public AnnualPassengers {
        Preconditions.require(value >= 0 && value <= MAX, INVALID,
                "Annual passengers must be between 0 and " + MAX + ", was " + value);
    }
}
