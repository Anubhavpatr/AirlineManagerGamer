package com.airlinemanager.world.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/** A point on the globe in decimal degrees (WGS 84). */
public record Coordinates(double latitude, double longitude) {

    public static final String INVALID = "world.invalid_coordinates";

    public Coordinates {
        Preconditions.require(Double.isFinite(latitude) && latitude >= -90 && latitude <= 90, INVALID,
                "Latitude must be between -90 and 90");
        Preconditions.require(Double.isFinite(longitude) && longitude >= -180 && longitude <= 180, INVALID,
                "Longitude must be between -180 and 180");
    }
}
