package com.airlinemanager.world.adapter.in.web;

import com.airlinemanager.world.WorldTestData;
import com.airlinemanager.world.application.port.in.AirportView;
import com.airlinemanager.world.application.port.in.ContinentSummary;
import com.airlinemanager.world.application.port.in.CountrySummary;
import com.airlinemanager.world.application.port.in.GameClockView;
import com.airlinemanager.world.application.port.in.GetAirportQuery;
import com.airlinemanager.world.application.port.in.GetGameClockQuery;
import com.airlinemanager.world.application.port.in.ListAirportsQuery;
import com.airlinemanager.world.application.port.in.ListContinentsQuery;
import com.airlinemanager.world.application.port.in.ListCountriesQuery;
import com.airlinemanager.world.application.port.in.ListCountryAirportsQuery;
import com.airlinemanager.world.config.SecurityConfig;
import com.airlinemanager.world.domain.exception.AirportNotFoundException;
import com.airlinemanager.world.domain.exception.CountryNotFoundException;
import com.airlinemanager.world.domain.exception.GameWorldNotStartedException;
import com.airlinemanager.world.domain.model.Airport;
import com.airlinemanager.world.domain.model.AirportMarketRules;
import com.airlinemanager.world.domain.model.AnnualPassengers;
import com.airlinemanager.world.domain.model.Continent;
import com.airlinemanager.world.domain.model.Coordinates;
import com.airlinemanager.world.domain.model.CountryCode;
import com.airlinemanager.world.domain.model.Iata;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(value = WorldController.class, properties = {
        "app.jwt.secret=test-secret-test-secret-test-secret-123",
        "app.jwt.issuer=airline-manager-auth"
})
@Import(SecurityConfig.class)
class WorldControllerTest {

    static final AirportView DXB = view(WorldTestData.dxb());

    static AirportView view(Airport airport) {
        return AirportView.of(airport, AirportMarketRules.DEFAULT);
    }

    @Autowired MockMvc mvc;
    @MockBean GetGameClockQuery getClock;
    @MockBean ListAirportsQuery listAirports;
    @MockBean GetAirportQuery getAirport;
    @MockBean ListContinentsQuery listContinents;
    @MockBean ListCountriesQuery listCountries;
    @MockBean ListCountryAirportsQuery listCountryAirports;

    @Test
    void clockReturnsGameTimeInWholeSecondsAndSpeed() throws Exception {
        given(getClock.getClock()).willReturn(new GameClockView(Instant.parse("2066-09-12T05:26:00.750Z"), 60));

        mvc.perform(get("/api/world/clock").with(jwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.now").value("2066-09-12T05:26:00Z"))
                .andExpect(jsonPath("$.speed").value(60));
    }

    @Test
    void clockNotStartedIs503ProblemWithCode() throws Exception {
        given(getClock.getClock()).willThrow(new GameWorldNotStartedException());

        mvc.perform(get("/api/world/clock").with(jwt()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("world.not_started"));
    }

    @Test
    void airportsWithSearchText() throws Exception {
        given(listAirports.listAirports("dubai")).willReturn(List.of(DXB));

        mvc.perform(get("/api/world/airports").param("q", "dubai").with(jwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].iata").value("DXB"))
                .andExpect(jsonPath("$[0].name").value("Dubai International Airport"))
                .andExpect(jsonPath("$[0].city").value("Dubai"))
                .andExpect(jsonPath("$[0].countryCode").value("AE"))
                .andExpect(jsonPath("$[0].latitude").value(25.2528))
                .andExpect(jsonPath("$[0].longitude").value(55.3644))
                .andExpect(jsonPath("$[0].runwayMeters").value(4447))
                .andExpect(jsonPath("$[0].runwayCategory").value(10))
                .andExpect(jsonPath("$[0].countryName").value("United Arab Emirates"))
                .andExpect(jsonPath("$[0].continent").value("AS"))
                .andExpect(jsonPath("$[0].annualPassengers").value(92_000_000))
                .andExpect(jsonPath("$[0].trafficStars").value(5))
                .andExpect(jsonPath("$[0].taxPerFlight").value(5_100))
                .andExpect(jsonPath("$[0].marketSize").value(10));
    }

    @Test
    void airportsWithoutSearchTextPassNull() throws Exception {
        given(listAirports.listAirports(null)).willReturn(List.of(DXB));

        mvc.perform(get("/api/world/airports").with(jwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void airportShowsItsRunwayCategory() throws Exception {
        Airport shortStrip = Airport.of(new Iata("SBH"), "Gustaf III Airport", "Gustavia",
                WorldTestData.BL, new Coordinates(17.9044, -62.8436), 646, new AnnualPassengers(180_000));
        given(getAirport.getAirport(new Iata("SBH"))).willReturn(view(shortStrip));

        mvc.perform(get("/api/world/airports/SBH").with(jwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.runwayMeters").value(646))
                .andExpect(jsonPath("$.runwayCategory").value(1))
                .andExpect(jsonPath("$.countryCode").value("BL"))
                .andExpect(jsonPath("$.countryName").value("Saint Barthélemy"))
                .andExpect(jsonPath("$.continent").value("NA"))
                .andExpect(jsonPath("$.annualPassengers").value(180_000))
                .andExpect(jsonPath("$.trafficStars").value(1))
                .andExpect(jsonPath("$.taxPerFlight").value(509))
                .andExpect(jsonPath("$.marketSize").value(1));
    }

    @Test
    void airportByIataIsCaseInsensitive() throws Exception {
        given(getAirport.getAirport(new Iata("DXB"))).willReturn(DXB);

        mvc.perform(get("/api/world/airports/dxb").with(jwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.iata").value("DXB"))
                .andExpect(jsonPath("$.runwayCategory").value(10));
    }

    @Test
    void unknownAirportIs404ProblemWithCode() throws Exception {
        given(getAirport.getAirport(any())).willThrow(new AirportNotFoundException(new Iata("XXX")));

        mvc.perform(get("/api/world/airports/XXX").with(jwt()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("world.airport_not_found"));
    }

    @Test
    void malformedIataIs400ProblemWithCode() throws Exception {
        mvc.perform(get("/api/world/airports/DUBAI").with(jwt()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("world.invalid_iata"));
        verifyNoInteractions(getAirport);
    }

    // --- airport browser (ADR 0014) ------------------------------------------------------------

    @Test
    void continentsWithTheirCounts() throws Exception {
        given(listContinents.listContinents()).willReturn(List.of(
                new ContinentSummary(Continent.AF, 31, 35), new ContinentSummary(Continent.EU, 41, 55)));

        mvc.perform(get("/api/world/continents").with(jwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].code").value("AF"))
                .andExpect(jsonPath("$[0].name").value("Africa"))
                .andExpect(jsonPath("$[0].countries").value(31))
                .andExpect(jsonPath("$[0].airports").value(35))
                .andExpect(jsonPath("$[1].code").value("EU"))
                .andExpect(jsonPath("$[1].name").value("Europe"))
                .andExpect(jsonPath("$[0].length()").value(4));
    }

    @Test
    void countriesOfAContinentAcceptLowerCase() throws Exception {
        given(listCountries.listCountries(Continent.EU)).willReturn(List.of(
                new CountrySummary(WorldTestData.FR, 2), new CountrySummary(WorldTestData.GB, 4)));

        mvc.perform(get("/api/world/continents/eu/countries").with(jwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].code").value("FR"))
                .andExpect(jsonPath("$[0].name").value("France"))
                .andExpect(jsonPath("$[0].continent").value("EU"))
                .andExpect(jsonPath("$[0].airports").value(2))
                .andExpect(jsonPath("$[1].code").value("GB"))
                .andExpect(jsonPath("$[0].length()").value(4));
    }

    @Test
    void unknownContinentIs404ProblemWithCode() throws Exception {
        mvc.perform(get("/api/world/continents/XX/countries").with(jwt()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("world.continent_not_found"));
        mvc.perform(get("/api/world/continents/Europe/countries").with(jwt()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("world.continent_not_found"));
        verifyNoInteractions(listCountries);
    }

    @Test
    void airportsOfACountryInTheOrderTheQueryGives() throws Exception {
        Airport lgw = WorldTestData.airport("LGW", "Gatwick Airport", "London", WorldTestData.GB, 41_000_000);
        Airport lhr = WorldTestData.airport("LHR", "Heathrow Airport", "London", WorldTestData.GB, 80_000_000);
        given(listCountryAirports.listAirports(new CountryCode("GB"))).willReturn(List.of(view(lhr), view(lgw)));

        mvc.perform(get("/api/world/countries/gb/airports").with(jwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].iata").value("LHR"))
                .andExpect(jsonPath("$[0].countryCode").value("GB"))
                .andExpect(jsonPath("$[0].countryName").value("United Kingdom"))
                .andExpect(jsonPath("$[0].continent").value("EU"))
                .andExpect(jsonPath("$[0].annualPassengers").value(80_000_000))
                .andExpect(jsonPath("$[0].trafficStars").value(5))
                .andExpect(jsonPath("$[0].taxPerFlight").value(4_500))
                .andExpect(jsonPath("$[0].runwayCategory").value(10))
                .andExpect(jsonPath("$[1].iata").value("LGW"))
                .andExpect(jsonPath("$[1].trafficStars").value(4))
                .andExpect(jsonPath("$[0].marketSize").value(10))
                .andExpect(jsonPath("$[1].marketSize").value(9));
    }

    @Test
    void unknownCountryIs404ProblemWithCode() throws Exception {
        given(listCountryAirports.listAirports(new CountryCode("ZZ")))
                .willThrow(new CountryNotFoundException(new CountryCode("ZZ")));

        mvc.perform(get("/api/world/countries/ZZ/airports").with(jwt()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("world.country_not_found"));
    }

    @Test
    void malformedCountryCodeIs400ProblemWithCode() throws Exception {
        mvc.perform(get("/api/world/countries/GBR/airports").with(jwt()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("world.invalid_country_code"));
        verifyNoInteractions(listCountryAirports);
    }

    @Test
    void withoutTokenIs401() throws Exception {
        mvc.perform(get("/api/world/clock")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/world/airports")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/world/continents")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/world/continents/EU/countries")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/world/countries/GB/airports")).andExpect(status().isUnauthorized());
        verifyNoInteractions(getClock, listAirports, listContinents, listCountries, listCountryAirports);
    }
}
