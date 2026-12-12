package com.airlinemanager.world.application.service;

import com.airlinemanager.world.application.port.in.AirportView;
import com.airlinemanager.world.application.port.in.GetAirportQuery;
import com.airlinemanager.world.application.port.out.AirportRepository;
import com.airlinemanager.world.domain.exception.AirportNotFoundException;
import com.airlinemanager.world.domain.model.AirportMarketRules;
import com.airlinemanager.world.domain.model.Iata;
import org.springframework.transaction.annotation.Transactional;

public class GetAirportService implements GetAirportQuery {

    private final AirportRepository airports;
    private final AirportMarketRules rules;

    public GetAirportService(AirportRepository airports, AirportMarketRules rules) {
        this.airports = airports;
        this.rules = rules;
    }

    @Override
    @Transactional(readOnly = true)
    public AirportView getAirport(Iata iata) {
        return airports.findByIata(iata).map(a -> AirportView.of(a, rules))
                .orElseThrow(() -> new AirportNotFoundException(iata));
    }
}
