package com.airlinemanager.world.application.service;

import com.airlinemanager.world.application.port.in.CountrySummary;
import com.airlinemanager.world.application.port.in.ListCountriesQuery;
import com.airlinemanager.world.application.port.out.AirportRepository;
import com.airlinemanager.world.application.port.out.CountryRepository;
import com.airlinemanager.world.domain.model.Continent;
import com.airlinemanager.world.domain.model.Country;
import com.airlinemanager.world.domain.model.CountryCode;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Step 2 of the airport browser: a continent's countries by name. */
public class ListCountriesService implements ListCountriesQuery {

    private final CountryRepository countries;
    private final AirportRepository airports;

    public ListCountriesService(CountryRepository countries, AirportRepository airports) {
        this.countries = countries;
        this.airports = airports;
    }

    @Override
    @Transactional(readOnly = true)
    public List<CountrySummary> listCountries(Continent continent) {
        Map<CountryCode, Integer> airportCounts = airports.countByCountry();
        return countries.findAll().stream()
                .filter(c -> c.continent() == continent)
                .sorted(Comparator.comparing(Country::name))
                .map(c -> new CountrySummary(c, airportCounts.getOrDefault(c.code(), 0)))
                .toList();
    }
}
