package com.airlinemanager.world.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * Tax per flight = {@code base + annualPassengers / passengersPerUnit}, integer division (rounded
 * down), whole CASH units. Bigger airports cost more; the defaults (ADR 0014) are a base of 500 and
 * one extra unit per 20,000 yearly passengers. Configurable.
 */
public record TaxPerFlightRule(long base, long passengersPerUnit) {

    public static final String INVALID = "world.invalid_tax_per_flight_rule";
    public static final TaxPerFlightRule DEFAULT = new TaxPerFlightRule(500L, 20_000L);

    public TaxPerFlightRule {
        Preconditions.require(base >= 0, INVALID, "Base must not be negative");
        Preconditions.require(passengersPerUnit > 0, INVALID, "Passengers per unit must be positive");
    }

    public TaxPerFlight taxFor(AnnualPassengers passengers) {
        Preconditions.requireNonNull(passengers, INVALID, "Passengers are required");
        return new TaxPerFlight(base + passengers.value() / passengersPerUnit);
    }
}
