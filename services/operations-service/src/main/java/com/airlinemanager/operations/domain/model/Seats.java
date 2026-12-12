package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/** Seats per class of one aircraft's cabin. */
public record Seats(int economy, int business, int first) {

    public static final String INVALID = "operations.invalid_seats";

    public Seats {
        Preconditions.require(economy >= 0 && business >= 0 && first >= 0, INVALID, "Seat counts must not be negative");
    }

    public int of(SeatClass seatClass) {
        return switch (seatClass) {
            case ECONOMY -> economy;
            case BUSINESS -> business;
            case FIRST -> first;
        };
    }

    /** Cabin units used by this layout: economy 1, business 2, first 3 per seat (ADR 0011). */
    public int cabinUnits() {
        return economy + 2 * business + 3 * first;
    }
}
