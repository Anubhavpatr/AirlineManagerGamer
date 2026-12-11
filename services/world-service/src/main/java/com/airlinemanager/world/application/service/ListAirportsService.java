package com.airlinemanager.world.application.service;

import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.world.application.port.in.ListAirportsQuery;
import com.airlinemanager.world.application.port.out.AirportRepository;
import com.airlinemanager.world.domain.model.Airport;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public class ListAirportsService implements ListAirportsQuery {

    static final String INVALID_SEARCH = "world.invalid_airport_search";

    private final AirportRepository airports;

    public ListAirportsService(AirportRepository airports) {
        this.airports = airports;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Airport> listAirports(String text) {
        if (text == null || text.isBlank()) {
            return airports.findAll();
        }
        String trimmed = text.trim();
        Preconditions.require(trimmed.length() <= MAX_SEARCH_LENGTH, INVALID_SEARCH,
                "Search text is longer than " + MAX_SEARCH_LENGTH + " characters");
        return airports.search(trimmed);
    }
}
