package com.airlinemanager.cargo.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.LocalDate;

/** A route's rate (CASH per tonne) from game day {@code effectiveFrom} until its next period. */
public record RatePeriod(LocalDate effectiveFrom, long rate) {

    public RatePeriod {
        Preconditions.requireNonNull(effectiveFrom, CargoMarket.INVALID, "effectiveFrom is required");
        Preconditions.require(rate > 0, CargoMarket.INVALID, "rate must be positive");
    }
}
