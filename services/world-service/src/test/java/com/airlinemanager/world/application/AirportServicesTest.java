package com.airlinemanager.world.application;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.world.application.InMemoryFakes.InMemoryAirportRepository;
import com.airlinemanager.world.application.service.GetAirportService;
import com.airlinemanager.world.application.service.ListAirportsService;
import com.airlinemanager.world.domain.exception.AirportNotFoundException;
import com.airlinemanager.world.domain.model.Airport;
import com.airlinemanager.world.domain.model.Coordinates;
import com.airlinemanager.world.domain.model.CountryCode;
import com.airlinemanager.world.domain.model.Iata;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AirportServicesTest {

    static Airport airport(String iata, String name, String city, String country) {
        return Airport.of(new Iata(iata), name, city, new CountryCode(country), new Coordinates(0, 0), 3500);
    }

    final InMemoryAirportRepository airports = new InMemoryAirportRepository().with(
            airport("LHR", "Heathrow Airport", "London", "GB"),
            airport("DXB", "Dubai International Airport", "Dubai", "AE"),
            airport("LGW", "Gatwick Airport", "London", "GB"));
    final ListAirportsService list = new ListAirportsService(airports);
    final GetAirportService get = new GetAirportService(airports);

    @Test
    void withoutSearchTextListsEveryAirportByIata() {
        assertThat(list.listAirports(null)).extracting(a -> a.iata().code()).containsExactly("DXB", "LGW", "LHR");
        assertThat(list.listAirports("  ")).hasSize(3);
        assertThat(airports.searches).isEmpty();
    }

    @Test
    void searchTextIsTrimmedAndMatchesCityNameOrIata() {
        assertThat(list.listAirports(" london ")).extracting(a -> a.iata().code()).containsExactly("LGW", "LHR");
        assertThat(airports.searches).containsExactly("london");
        assertThat(list.listAirports("dxb")).extracting(a -> a.iata().code()).containsExactly("DXB");
    }

    @Test
    void searchTextHasAMaximumLength() {
        assertThatThrownBy(() -> list.listAirports("x".repeat(101)))
                .isInstanceOf(InvariantViolationException.class)
                .hasFieldOrPropertyWithValue("code", "world.invalid_airport_search");
    }

    @Test
    void getByIata() {
        assertThat(get.getAirport(new Iata("DXB")).city()).isEqualTo("Dubai");
        assertThatThrownBy(() -> get.getAirport(new Iata("XXX")))
                .isInstanceOf(AirportNotFoundException.class)
                .hasFieldOrPropertyWithValue("code", "world.airport_not_found");
    }
}
