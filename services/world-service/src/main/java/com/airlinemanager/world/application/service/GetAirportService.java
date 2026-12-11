package com.airlinemanager.world.application.service;

import com.airlinemanager.world.application.port.in.GetAirportQuery;
import com.airlinemanager.world.application.port.out.AirportRepository;
import com.airlinemanager.world.domain.exception.AirportNotFoundException;
import com.airlinemanager.world.domain.model.Airport;
import com.airlinemanager.world.domain.model.Iata;
import org.springframework.transaction.annotation.Transactional;

public class GetAirportService implements GetAirportQuery {

    private final AirportRepository airports;

    public GetAirportService(AirportRepository airports) {
        this.airports = airports;
    }

    @Override
    @Transactional(readOnly = true)
    public Airport getAirport(Iata iata) {
        return airports.findByIata(iata).orElseThrow(() -> new AirportNotFoundException(iata));
    }
}
