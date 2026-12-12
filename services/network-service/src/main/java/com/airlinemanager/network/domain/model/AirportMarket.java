package com.airlinemanager.network.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * What the Network context needs to price and audit a route at an airport: where it is, its runway
 * category, its yearly passengers, its traffic stars and its tax per flight. A snapshot of World's
 * data (ADR 0014), taken when a hub is bought or an audit requested; never re-read.
 *
 * @param runwayCategory   1..10 (World, from the longest runway); aircraft categories 1..this are accepted
 * @param annualPassengers passengers per year, whole number
 * @param trafficStars     1..5 (World's rating of {@code annualPassengers})
 * @param taxPerFlight     whole CASH units per departure
 */
public record AirportMarket(AirportRef airport, int runwayCategory, long annualPassengers, int trafficStars,
                            long taxPerFlight) {

    public static final String INVALID = "network.invalid_airport";

    public AirportMarket {
        Preconditions.requireNonNull(airport, INVALID, "Airport is required");
        Preconditions.require(runwayCategory >= 1 && runwayCategory <= 10, INVALID,
                "Runway category must be 1..10");
        Preconditions.require(annualPassengers >= 0, INVALID, "Yearly passengers must not be negative");
        Preconditions.require(trafficStars >= 1 && trafficStars <= 5, INVALID, "Traffic stars must be 1..5");
        Preconditions.require(taxPerFlight >= 0, INVALID, "Tax per flight must not be negative");
    }

    public Iata iata() {
        return airport.iata();
    }

    public Coordinates location() {
        return airport.location();
    }
}
