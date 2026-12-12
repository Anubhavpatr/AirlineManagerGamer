package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/** Ticket prices of one route, per class, in whole CASH units; every fare is positive. */
public record Fares(long economy, long business, long first) {

    public static final String INVALID = "operations.invalid_fares";

    public Fares {
        Preconditions.require(economy > 0 && business > 0 && first > 0, INVALID, "Every fare must be positive");
    }

    public long of(SeatClass seatClass) {
        return switch (seatClass) {
            case ECONOMY -> economy;
            case BUSINESS -> business;
            case FIRST -> first;
        };
    }

    public PerClass<Long> perClass() {
        return new PerClass<>(economy, business, first);
    }
}
