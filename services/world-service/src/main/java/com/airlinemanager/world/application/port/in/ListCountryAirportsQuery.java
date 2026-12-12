package com.airlinemanager.world.application.port.in;

import com.airlinemanager.world.domain.model.CountryCode;

import java.util.List;

public interface ListCountryAirportsQuery {

    /**
     * The country's airports, busiest first (yearly passengers descending, then IATA code).
     *
     * @throws com.airlinemanager.world.domain.exception.CountryNotFoundException
     */
    List<AirportView> listAirports(CountryCode country);
}
