package com.airlinemanager.world.application.port.in;

import com.airlinemanager.world.domain.model.Airport;

import java.util.List;

public interface ListAirportsQuery {

    int MAX_SEARCH_LENGTH = 100;

    /**
     * All airports ordered by IATA code, or only those whose name, city or IATA code contains
     * {@code text} (case-insensitive) when it is not blank.
     *
     * @throws com.airlinemanager.domaincore.InvariantViolationException if {@code text} is too long
     */
    List<Airport> listAirports(String text);
}
