package com.airlinemanager.network.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * The two airports of a route, unordered: DXB–LHR and LHR–DXB are the same pair. Stored sorted
 * ({@code first < second}). A player has at most one pending or active route per pair.
 */
public record AirportPair(Iata first, Iata second) {

    public static final String INVALID = "network.invalid_airport_pair";

    public AirportPair {
        Preconditions.requireNonNull(first, INVALID, "Both airports are required");
        Preconditions.requireNonNull(second, INVALID, "Both airports are required");
        Preconditions.require(first.compareTo(second) < 0, INVALID, "A pair is two different airports, sorted");
    }

    /** @throws com.airlinemanager.network.domain.exception.SameAirportException if {@code a} equals {@code b} */
    public static AirportPair of(Iata a, Iata b) {
        Route.requireDifferent(a, b);
        return a.compareTo(b) < 0 ? new AirportPair(a, b) : new AirportPair(b, a);
    }

    /** Stable text form, e.g. {@code DXB-LHR}; used for lock keys. */
    public String key() {
        return first.code() + "-" + second.code();
    }

    @Override
    public String toString() {
        return key();
    }
}
