package com.airlinemanager.world.application.service;

import com.airlinemanager.world.application.port.in.ContinentSummary;
import com.airlinemanager.world.application.port.in.ListContinentsQuery;
import com.airlinemanager.world.application.port.out.AirportRepository;
import com.airlinemanager.world.application.port.out.CountryRepository;
import com.airlinemanager.world.domain.model.Continent;
import com.airlinemanager.world.domain.model.Country;
import com.airlinemanager.world.domain.model.CountryCode;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** Step 1 of the airport browser: every continent, also one without countries (counts 0). */
public class ListContinentsService implements ListContinentsQuery {

    private final CountryRepository countries;
    private final AirportRepository airports;

    public ListContinentsService(CountryRepository countries, AirportRepository airports) {
        this.countries = countries;
        this.airports = airports;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ContinentSummary> listContinents() {
        List<Country> all = countries.findAll();
        Map<CountryCode, Integer> airportCounts = airports.countByCountry();
        return Arrays.stream(Continent.values()).map(continent -> {
            List<Country> in = all.stream().filter(c -> c.continent() == continent).toList();
            int airportCount = in.stream().mapToInt(c -> airportCounts.getOrDefault(c.code(), 0)).sum();
            return new ContinentSummary(continent, in.size(), airportCount);
        }).toList();
    }
}
