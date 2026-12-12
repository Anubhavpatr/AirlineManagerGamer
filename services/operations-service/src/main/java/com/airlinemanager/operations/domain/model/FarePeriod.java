package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.LocalDate;

/** Fares of a route from game day {@code effectiveFrom} on (a row of {@code fares_history}). */
public record FarePeriod(LocalDate effectiveFrom, Fares fares) {

    public FarePeriod {
        Preconditions.requireNonNull(effectiveFrom, Fares.INVALID, "effectiveFrom is required");
        Preconditions.requireNonNull(fares, Fares.INVALID, "fares are required");
    }
}
