package com.airlinemanager.world.adapter.in.web;

import com.airlinemanager.world.application.port.in.AirportView;
import com.airlinemanager.world.domain.model.Airport;

/**
 * An airport as the API shows it. {@code countryName}, {@code continent}, {@code annualPassengers},
 * {@code trafficStars} (1..5) and {@code taxPerFlight} (whole CASH) were added in ADR 0014, additive;
 * {@code marketSize} (1..10) in ADR 0023, additive.
 */
record AirportResponse(String iata, String name, String city, String countryCode,
                       double latitude, double longitude, int runwayMeters,
                       int runwayCategory, String countryName, String continent,
                       long annualPassengers, int trafficStars, long taxPerFlight, int marketSize) {

    static AirportResponse from(AirportView view) {
        Airport a = view.airport();
        return new AirportResponse(a.iata().code(), a.name(), a.city(), a.countryCode().code(),
                a.location().latitude(), a.location().longitude(), a.runwayMeters(),
                a.runwayCategory().value(), a.country().name(), a.country().continent().code(),
                a.annualPassengers().value(), view.trafficStars().value(), view.taxPerFlight().amount(),
                view.marketSize().value());
    }
}
