package com.airlinemanager.world.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/** The airport tax charged per flight, in whole CASH units. Derived by a {@link TaxPerFlightRule} (ADR 0014). */
public record TaxPerFlight(long amount) {

    public static final String INVALID = "world.invalid_tax_per_flight";

    public TaxPerFlight {
        Preconditions.require(amount >= 0, INVALID, "Tax per flight must not be negative, was " + amount);
    }
}
