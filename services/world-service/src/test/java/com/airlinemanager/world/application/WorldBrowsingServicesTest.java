package com.airlinemanager.world.application;

import com.airlinemanager.world.WorldTestData;
import com.airlinemanager.world.application.InMemoryFakes.InMemoryAirportRepository;
import com.airlinemanager.world.application.InMemoryFakes.InMemoryCountryRepository;
import com.airlinemanager.world.application.port.in.AirportView;
import com.airlinemanager.world.application.port.in.ContinentSummary;
import com.airlinemanager.world.application.port.in.CountrySummary;
import com.airlinemanager.world.application.service.ListContinentsService;
import com.airlinemanager.world.application.service.ListCountriesService;
import com.airlinemanager.world.application.service.ListCountryAirportsService;
import com.airlinemanager.world.domain.exception.CountryNotFoundException;
import com.airlinemanager.world.domain.model.AirportMarketRules;
import com.airlinemanager.world.domain.model.Continent;
import com.airlinemanager.world.domain.model.Country;
import com.airlinemanager.world.domain.model.CountryCode;
import org.junit.jupiter.api.Test;

import static com.airlinemanager.world.WorldTestData.airport;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

/** The airport browser: continents → countries → airports (ADR 0014). */
class WorldBrowsingServicesTest {

    static final Country DE = WorldTestData.country("DE", "Germany", Continent.EU);
    static final Country NZ = WorldTestData.country("NZ", "New Zealand", Continent.OC);
    static final Country ATLANTIS = WorldTestData.country("AQ", "Atlantis", Continent.EU);

    final InMemoryCountryRepository countries = new InMemoryCountryRepository()
            .with(WorldTestData.GB, DE, WorldTestData.FR, WorldTestData.AE, NZ, ATLANTIS);
    final InMemoryAirportRepository airports = new InMemoryAirportRepository().with(
            airport("LGW", "Gatwick Airport", "London", WorldTestData.GB, 41_000_000),
            airport("LHR", "Heathrow Airport", "London", WorldTestData.GB, 80_000_000),
            airport("STN", "London Stansted Airport", "London", WorldTestData.GB, 28_000_000),
            airport("XXL", "Tie Airport", "Tie", WorldTestData.GB, 28_000_000),
            airport("FRA", "Frankfurt Airport", "Frankfurt", DE, 61_000_000),
            airport("CDG", "Paris Charles de Gaulle Airport", "Paris", WorldTestData.FR, 70_000_000),
            WorldTestData.dxb(),
            airport("AKL", "Auckland Airport", "Auckland", NZ, 19_000_000));

    final ListContinentsService continents = new ListContinentsService(countries, airports);
    final ListCountriesService countriesOf = new ListCountriesService(countries, airports);
    final ListCountryAirportsService airportsOf =
            new ListCountryAirportsService(countries, airports, AirportMarketRules.DEFAULT);

    @Test
    void everyContinentIsListedInOrderWithItsCounts() {
        assertThat(continents.listContinents())
                .extracting(ContinentSummary::continent, ContinentSummary::countries, ContinentSummary::airports)
                .containsExactly(
                        tuple(Continent.AF, 0, 0),
                        tuple(Continent.AS, 1, 1),
                        tuple(Continent.EU, 4, 6),
                        tuple(Continent.NA, 0, 0),
                        tuple(Continent.SA, 0, 0),
                        tuple(Continent.OC, 1, 1));
    }

    @Test
    void aContinentsCountriesAreSortedByNameWithAirportCounts() {
        assertThat(countriesOf.listCountries(Continent.EU))
                .extracting(c -> c.country().name(), CountrySummary::airports)
                .containsExactly(tuple("Atlantis", 0), tuple("France", 1), tuple("Germany", 1),
                        tuple("United Kingdom", 4));
        assertThat(countriesOf.listCountries(Continent.AF)).isEmpty();
    }

    @Test
    void aCountrysAirportsAreBusiestFirstThenByIata() {
        assertThat(airportsOf.listAirports(new CountryCode("GB")))
                .extracting(v -> v.airport().iata().code())
                .containsExactly("LHR", "LGW", "STN", "XXL");
    }

    @Test
    void airportsOfACountryCarryTheirMarketFigures() {
        AirportView lhr = airportsOf.listAirports(new CountryCode("GB")).get(0);
        assertThat(lhr.trafficStars().value()).isEqualTo(5);
        assertThat(lhr.taxPerFlight().amount()).isEqualTo(4_500);
        assertThat(lhr.airport().country().name()).isEqualTo("United Kingdom");
    }

    @Test
    void aKnownCountryWithoutAirportsIsAnEmptyList() {
        assertThat(airportsOf.listAirports(new CountryCode("AQ"))).isEmpty();
    }

    @Test
    void anUnknownCountryIsNotFound() {
        assertThatThrownBy(() -> airportsOf.listAirports(new CountryCode("ZZ")))
                .isInstanceOf(CountryNotFoundException.class)
                .hasFieldOrPropertyWithValue("code", "world.country_not_found");
    }
}
