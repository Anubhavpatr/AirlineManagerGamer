package com.airlinemanager.network.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * What the Network context needs to know about an airport: its code and where it is. A snapshot
 * taken from the World context when a route is opened; never re-read.
 */
public record AirportRef(Iata iata, Coordinates location) {

    public AirportRef {
        Preconditions.requireNonNull(iata, Iata.INVALID, "IATA code is required");
        Preconditions.requireNonNull(location, Coordinates.INVALID, "Coordinates are required");
    }
}
