package com.airlinemanager.world.application.service;

import com.airlinemanager.world.application.port.in.AirportView;
import com.airlinemanager.world.application.port.in.ListCountryAirportsQuery;
import com.airlinemanager.world.application.port.out.AirportRepository;
import com.airlinemanager.world.application.port.out.CountryRepository;
import com.airlinemanager.world.domain.exception.CountryNotFoundException;
import com.airlinemanager.world.domain.model.AirportMarketRules;
import com.airlinemanager.world.domain.model.CountryCode;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Step 3 of the airport browser: a country's airports, busiest first. */
public class ListCountryAirportsService implements ListCountryAirportsQuery {

    private final CountryRepository countries;
    private final AirportRepository airports;
    private final AirportMarketRules rules;

    public ListCountryAirportsService(CountryRepository countries, AirportRepository airports,
                                      AirportMarketRules rules) {
        this.countries = countries;
        this.airports = airports;
        this.rules = rules;
    }

    @Override
    @Transactional(readOnly = true)
    public List<AirportView> listAirports(CountryCode country) {
        if (countries.findByCode(country).isEmpty()) {
            throw new CountryNotFoundException(country);
        }
        return airports.findByCountry(country).stream().map(a -> AirportView.of(a, rules)).toList();
    }
}
