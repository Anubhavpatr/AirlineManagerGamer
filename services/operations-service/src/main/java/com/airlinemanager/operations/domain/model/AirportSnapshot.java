package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/** What an audit needs of an airport, from the World context: position, traffic stars and market size. */
public record AirportSnapshot(Iata iata, double latitude, double longitude, int trafficStars, MarketSize marketSize) {

    public static final String INVALID = "operations.invalid_airport";
    private static final double EARTH_RADIUS_KM = 6371.0;

    public AirportSnapshot {
        Preconditions.requireNonNull(iata, INVALID, "iata is required");
        Preconditions.require(latitude >= -90 && latitude <= 90 && longitude >= -180 && longitude <= 180, INVALID,
                "Coordinates out of range");
        Preconditions.require(trafficStars >= 1 && trafficStars <= 5, INVALID, "Traffic stars are 1 to 5");
        Preconditions.requireNonNull(marketSize, INVALID, "marketSize is required");
    }

    /** Great-circle distance in whole km (haversine, as the Network context computes route distances). */
    public long distanceKmTo(AirportSnapshot other) {
        double lat1 = Math.toRadians(latitude);
        double lat2 = Math.toRadians(other.latitude);
        double dLat = lat2 - lat1;
        double dLon = Math.toRadians(other.longitude - longitude);
        double h = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(lat1) * Math.cos(lat2) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return Math.round(EARTH_RADIUS_KM * 2 * Math.asin(Math.min(1.0, Math.sqrt(h))));
    }
}
