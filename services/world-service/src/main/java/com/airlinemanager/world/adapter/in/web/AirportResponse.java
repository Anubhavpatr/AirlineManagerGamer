package com.airlinemanager.world.adapter.in.web;

import com.airlinemanager.world.domain.model.Airport;

record AirportResponse(String iata, String name, String city, String countryCode,
                       double latitude, double longitude, int runwayMeters,
                       int runwayCategory) {

    static AirportResponse from(Airport a) {
        return new AirportResponse(a.iata().code(), a.name(), a.city(), a.country().code(),
                a.location().latitude(), a.location().longitude(), a.runwayMeters(),
                a.runwayCategory().value());
    }
}
