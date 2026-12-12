package com.airlinemanager.world.application;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.world.WorldTestData;
import com.airlinemanager.world.application.InMemoryFakes.InMemoryAirportRepository;
import com.airlinemanager.world.application.port.in.AirportView;
import com.airlinemanager.world.application.service.GetAirportService;
import com.airlinemanager.world.application.service.ListAirportsService;
import com.airlinemanager.world.domain.exception.AirportNotFoundException;
import com.airlinemanager.world.domain.model.AirportMarketRules;
import com.airlinemanager.world.domain.model.Iata;
import com.airlinemanager.world.domain.model.TaxPerFlight;
import com.airlinemanager.world.domain.model.TaxPerFlightRule;
import com.airlinemanager.world.domain.model.TrafficStars;
import com.airlinemanager.world.domain.model.TrafficStarsRule;
import org.junit.jupiter.api.Test;

import static com.airlinemanager.world.WorldTestData.airport;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AirportServicesTest {

    final InMemoryAirportRepository airports = new InMemoryAirportRepository().with(
            airport("LHR", "Heathrow Airport", "London", WorldTestData.GB, 80_000_000),
            WorldTestData.dxb(),
            airport("LGW", "Gatwick Airport", "London", WorldTestData.GB, 41_000_000));
    final ListAirportsService list = new ListAirportsService(airports, AirportMarketRules.DEFAULT);
    final GetAirportService get = new GetAirportService(airports, AirportMarketRules.DEFAULT);

    static String iata(AirportView v) {
        return v.airport().iata().code();
    }

    @Test
    void withoutSearchTextListsEveryAirportByIata() {
        assertThat(list.listAirports(null)).extracting(AirportServicesTest::iata).containsExactly("DXB", "LGW", "LHR");
        assertThat(list.listAirports("  ")).hasSize(3);
        assertThat(airports.searches).isEmpty();
    }

    @Test
    void searchTextIsTrimmedAndMatchesCityNameOrIata() {
        assertThat(list.listAirports(" london ")).extracting(AirportServicesTest::iata).containsExactly("LGW", "LHR");
        assertThat(airports.searches).containsExactly("london");
        assertThat(list.listAirports("dxb")).extracting(AirportServicesTest::iata).containsExactly("DXB");
    }

    @Test
    void searchTextHasAMaximumLength() {
        assertThatThrownBy(() -> list.listAirports("x".repeat(101)))
                .isInstanceOf(InvariantViolationException.class)
                .hasFieldOrPropertyWithValue("code", "world.invalid_airport_search");
    }

    @Test
    void getByIata() {
        assertThat(get.getAirport(new Iata("DXB")).airport().city()).isEqualTo("Dubai");
        assertThatThrownBy(() -> get.getAirport(new Iata("XXX")))
                .isInstanceOf(AirportNotFoundException.class)
                .hasFieldOrPropertyWithValue("code", "world.airport_not_found");
    }

    @Test
    void everyAirportComesWithItsMarketFigures() {
        AirportView dxb = get.getAirport(new Iata("DXB"));
        assertThat(dxb.trafficStars()).isEqualTo(new TrafficStars(5));
        assertThat(dxb.taxPerFlight()).isEqualTo(new TaxPerFlight(5_100));
        assertThat(dxb.marketSize()).isEqualTo(new com.airlinemanager.world.domain.model.MarketSize(10));
        assertThat(list.listAirports("gatwick")).singleElement().satisfies(v -> {
            assertThat(v.trafficStars()).isEqualTo(new TrafficStars(4));
            assertThat(v.taxPerFlight()).isEqualTo(new TaxPerFlight(2_550));
            assertThat(v.marketSize().value()).isEqualTo(9);
        });
    }

    @Test
    void theConfiguredRulesAreUsed() {
        AirportMarketRules rules = new AirportMarketRules(new TrafficStarsRule(100_000_000, 200_000_000,
                300_000_000, 400_000_000), new TaxPerFlightRule(0, 1_000_000));
        AirportView dxb = new GetAirportService(airports, rules).getAirport(new Iata("DXB"));
        assertThat(dxb.trafficStars()).isEqualTo(new TrafficStars(1));
        assertThat(dxb.taxPerFlight()).isEqualTo(new TaxPerFlight(92));
    }
}
