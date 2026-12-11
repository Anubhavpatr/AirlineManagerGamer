package com.airlinemanager.homeview.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/** A position on the globe in decimal degrees. */
public record Coordinates(double lat, double lon) {

    public static final String INVALID = "home.invalid_coordinates";

    public Coordinates {
        Preconditions.require(lat >= -90 && lat <= 90, INVALID, "Latitude must be between -90 and 90");
        Preconditions.require(lon >= -180 && lon <= 180, INVALID, "Longitude must be between -180 and 180");
    }
}
