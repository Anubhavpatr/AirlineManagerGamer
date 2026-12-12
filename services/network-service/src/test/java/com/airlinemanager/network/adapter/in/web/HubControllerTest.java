package com.airlinemanager.network.adapter.in.web;

import com.airlinemanager.network.application.port.in.BuyHubCommand;
import com.airlinemanager.network.application.port.in.BuyHubUseCase;
import com.airlinemanager.network.application.port.in.GetHubsQuery;
import com.airlinemanager.network.application.port.in.HubQuoteView;
import com.airlinemanager.network.application.port.in.HubView;
import com.airlinemanager.network.config.SecurityConfig;
import com.airlinemanager.network.domain.exception.AirportNotFoundException;
import com.airlinemanager.network.domain.exception.AirportsUnavailableException;
import com.airlinemanager.network.domain.exception.HubAlreadyExistsException;
import com.airlinemanager.network.domain.exception.HubNotFoundException;
import com.airlinemanager.network.domain.model.HubId;
import com.airlinemanager.network.domain.model.HubStatus;
import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.PlayerId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(value = HubController.class, properties = {
        "app.jwt.secret=test-secret-test-secret-test-secret-123",
        "app.jwt.issuer=airline-manager-auth"
})
@Import(SecurityConfig.class)
class HubControllerTest {

    static final String PLAYER = "11111111-1111-1111-1111-111111111111";
    static final PlayerId PLAYER_ID = PlayerId.of(PLAYER);
    static final HubId HUB_ID = HubId.of("44444444-4444-4444-4444-444444444444");
    static final Instant T0 = Instant.parse("2026-12-11T10:00:00Z");
    static final HubView FREE_DXB = new HubView(HUB_ID, new Iata("DXB"), "Dubai International", "Dubai", "AE",
            HubStatus.ACTIVE, 0, true, 10, 87_000_000, 4_850, 2, 11_000, null, T0, T0);
    static final HubView PENDING_LHR = new HubView(HubId.of("55555555-5555-5555-5555-555555555555"), new Iata("LHR"),
            "Heathrow", "London", "GB", HubStatus.PENDING_PAYMENT, 1_350_000, false, 10, 80_000_000, 4_500, 0, 0, null,
            T0.plusSeconds(60), null);

    static RequestPostProcessor player() {
        return jwt().jwt(j -> j.subject(PLAYER));
    }

    @Autowired MockMvc mvc;
    @MockBean BuyHubUseCase buyHub;
    @MockBean GetHubsQuery getHubs;

    @Test
    void buyIs202WithHubIdStatusAndPriceForTheTokensPlayer() throws Exception {
        given(buyHub.buy(new BuyHubCommand(PLAYER_ID, new Iata("DXB")))).willReturn(FREE_DXB);

        mvc.perform(post("/api/network/hubs").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"iata\":\" dxb \",\"playerId\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$.hubId").value(HUB_ID.toString()))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.price").value(0));
    }

    @Test
    void listReturnsTheContractShape() throws Exception {
        given(getHubs.listHubs(PLAYER_ID)).willReturn(List.of(FREE_DXB, PENDING_LHR));

        mvc.perform(get("/api/network/hubs").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].length()").value(16))
                .andExpect(jsonPath("$[0].hubId").value(HUB_ID.toString()))
                .andExpect(jsonPath("$[0].iata").value("DXB"))
                .andExpect(jsonPath("$[0].name").value("Dubai International"))
                .andExpect(jsonPath("$[0].city").value("Dubai"))
                .andExpect(jsonPath("$[0].countryCode").value("AE"))
                .andExpect(jsonPath("$[0].status").value("ACTIVE"))
                .andExpect(jsonPath("$[0].price").value(0))
                .andExpect(jsonPath("$[0].free").value(true))
                .andExpect(jsonPath("$[0].runwayCategory").value(10))
                .andExpect(jsonPath("$[0].annualPassengers").value(87_000_000))
                .andExpect(jsonPath("$[0].taxPerFlight").value(4_850))
                .andExpect(jsonPath("$[0].routeCount").value(2))
                .andExpect(jsonPath("$[0].totalRouteKm").value(11_000))
                .andExpect(jsonPath("$[0].cancelReason").isEmpty())
                .andExpect(jsonPath("$[0].requestedAt").value("2026-12-11T10:00:00Z"))
                .andExpect(jsonPath("$[0].activeAt").value("2026-12-11T10:00:00Z"))
                .andExpect(jsonPath("$[1].status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$[1].free").value(false))
                .andExpect(jsonPath("$[1].activeAt").isEmpty());
    }

    @Test
    void getOneHub() throws Exception {
        given(getHubs.getHub(PLAYER_ID, HUB_ID)).willReturn(FREE_DXB);

        mvc.perform(get("/api/network/hubs/" + HUB_ID).with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.iata").value("DXB"));
    }

    @Test
    void unknownOrMalformedHubIdIs404() throws Exception {
        given(getHubs.getHub(any(), any())).willThrow(new HubNotFoundException(HUB_ID.toString()));

        mvc.perform(get("/api/network/hubs/" + HUB_ID).with(player()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("network.hub_not_found"));
        mvc.perform(get("/api/network/hubs/nope").with(player()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("network.hub_not_found"));
    }

    @Test
    void quoteReturnsTheContractShape() throws Exception {
        given(getHubs.quote(PLAYER_ID, new Iata("LHR"))).willReturn(new HubQuoteView(new Iata("LHR"), 1_350_000, false,
                1));

        mvc.perform(get("/api/network/hubs/quote").param("iata", "lhr").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$.iata").value("LHR"))
                .andExpect(jsonPath("$.price").value(1_350_000))
                .andExpect(jsonPath("$.free").value(false))
                .andExpect(jsonPath("$.hubsOwned").value(1));
    }

    @Test
    void quoteNeedsAValidIata() throws Exception {
        mvc.perform(get("/api/network/hubs/quote").with(player()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("request.invalid"));
        mvc.perform(get("/api/network/hubs/quote").param("iata", "DUBAI").with(player()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("network.invalid_iata"));
        verifyNoInteractions(getHubs);
    }

    @Test
    void buyErrors() throws Exception {
        mvc.perform(post("/api/network/hubs").with(player()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("request.invalid"));
        verifyNoInteractions(buyHub);
        expectBuyError(new HubAlreadyExistsException(new Iata("DXB")), 409, "network.hub_exists");
        expectBuyError(new AirportNotFoundException(new Iata("XXX")), 404, "network.airport_not_found");
        expectBuyError(new AirportsUnavailableException("down"), 503, "network.airports_unavailable");
    }

    void expectBuyError(RuntimeException error, int status, String code) throws Exception {
        willThrow(error).given(buyHub).buy(any());
        mvc.perform(post("/api/network/hubs").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"iata\":\"DXB\"}"))
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code));
    }

    @Test
    void withoutTokenIs401() throws Exception {
        mvc.perform(get("/api/network/hubs")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/network/hubs").contentType(MediaType.APPLICATION_JSON).content("{\"iata\":\"DXB\"}"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(buyHub, getHubs);
    }
}
