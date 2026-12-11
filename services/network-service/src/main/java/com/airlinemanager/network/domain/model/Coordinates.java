package com.airlinemanager.network.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/** A point on the globe in decimal degrees (WGS 84). */
public record Coordinates(double latitude, double longitude) {

    public static final String INVALID = "network.invalid_coordinates";

    /** Mean Earth radius used for great-circle distances. */
    public static final double EARTH_RADIUS_KM = 6371.0;

    public Coordinates {
        Preconditions.require(Double.isFinite(latitude) && latitude >= -90 && latitude <= 90, INVALID,
                "Latitude must be between -90 and 90");
        Preconditions.require(Double.isFinite(longitude) && longitude >= -180 && longitude <= 180, INVALID,
                "Longitude must be between -180 and 180");
    }

    /** Great-circle (haversine) distance on a sphere of {@value #EARTH_RADIUS_KM} km, rounded to whole km. */
    public long distanceKmTo(Coordinates other) {
        double lat1 = Math.toRadians(latitude);
        double lat2 = Math.toRadians(other.latitude);
        double dLat = lat2 - lat1;
        double dLon = Math.toRadians(other.longitude - longitude);
        double h = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(lat1) * Math.cos(lat2) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double centralAngle = 2 * Math.asin(Math.min(1.0, Math.sqrt(h)));
        return Math.round(EARTH_RADIUS_KM * centralAngle);
    }
}
