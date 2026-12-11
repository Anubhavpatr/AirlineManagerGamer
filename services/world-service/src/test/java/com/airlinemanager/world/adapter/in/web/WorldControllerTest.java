package com.airlinemanager.world.adapter.in.web;

import com.airlinemanager.world.application.port.in.GameClockView;
import com.airlinemanager.world.application.port.in.GetAirportQuery;
import com.airlinemanager.world.application.port.in.GetGameClockQuery;
import com.airlinemanager.world.application.port.in.ListAirportsQuery;
import com.airlinemanager.world.config.SecurityConfig;
import com.airlinemanager.world.domain.exception.AirportNotFoundException;
import com.airlinemanager.world.domain.exception.GameWorldNotStartedException;
import com.airlinemanager.world.domain.model.Airport;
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

    static final Airport DXB = Airport.of(new Iata("DXB"), "Dubai International Airport", "Dubai",
            new CountryCode("AE"), new Coordinates(25.2528, 55.3644), 4447);

    @Autowired MockMvc mvc;
    @MockBean GetGameClockQuery getClock;
    @MockBean ListAirportsQuery listAirports;
    @MockBean GetAirportQuery getAirport;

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
                .andExpect(jsonPath("$[0].runwayCategory").value(10));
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
                new CountryCode("BL"), new Coordinates(17.9044, -62.8436), 646);
        given(getAirport.getAirport(new Iata("SBH"))).willReturn(shortStrip);

        mvc.perform(get("/api/world/airports/SBH").with(jwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.runwayMeters").value(646))
                .andExpect(jsonPath("$.runwayCategory").value(1));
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

    @Test
    void withoutTokenIs401() throws Exception {
        mvc.perform(get("/api/world/clock")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/world/airports")).andExpect(status().isUnauthorized());
        verifyNoInteractions(getClock, listAirports);
    }
}
