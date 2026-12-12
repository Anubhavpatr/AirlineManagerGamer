package com.airlinemanager.network.adapter.in.web;

import com.airlinemanager.network.application.port.in.CloseRouteUseCase;
import com.airlinemanager.network.application.port.in.GetRoutesQuery;
import com.airlinemanager.network.application.port.in.OpenRouteCommand;
import com.airlinemanager.network.application.port.in.OpenRouteUseCase;
import com.airlinemanager.network.application.port.in.QuoteRouteQuery;
import com.airlinemanager.network.application.port.in.RouteQuoteView;
import com.airlinemanager.network.application.port.in.RouteView;
import com.airlinemanager.network.config.SecurityConfig;
import com.airlinemanager.network.domain.exception.AirportNotFoundException;
import com.airlinemanager.network.domain.exception.AirportsUnavailableException;
import com.airlinemanager.network.domain.exception.HubRequiredException;
import com.airlinemanager.network.domain.exception.TooCloseException;
import com.airlinemanager.network.domain.exception.RouteAlreadyExistsException;
import com.airlinemanager.network.domain.exception.RouteNotActiveException;
import com.airlinemanager.network.domain.exception.RouteNotFoundException;
import com.airlinemanager.network.domain.exception.SameAirportException;
import com.airlinemanager.network.domain.model.AirportPair;
import com.airlinemanager.network.domain.model.HubId;
import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.Money;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RouteId;
import com.airlinemanager.network.domain.model.RouteQuote;
import com.airlinemanager.network.domain.model.RouteStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(value = RouteController.class, properties = {
        "app.jwt.secret=test-secret-test-secret-test-secret-123",
        "app.jwt.issuer=airline-manager-auth"
})
@Import(SecurityConfig.class)
class RouteControllerTest {

    static final String PLAYER = "11111111-1111-1111-1111-111111111111";
    static final PlayerId PLAYER_ID = PlayerId.of(PLAYER);
    static final RouteId ROUTE_ID = RouteId.of("22222222-2222-2222-2222-222222222222");
    static final HubId HUB_ID = HubId.of("44444444-4444-4444-4444-444444444444");
    static final RouteView PENDING = new RouteView(ROUTE_ID, HUB_ID, new Iata("DXB"), new Iata("LHR"),
            RouteStatus.PENDING_PAYMENT, 179_370, 597_900, 70, 5_479, null, Instant.parse("2026-12-11T10:00:00Z"),
            null);
    /** A route from before hubs: no hub, no discount. */
    static final RouteView CANCELLED = new RouteView(RouteId.of("33333333-3333-3333-3333-333333333333"), null,
            new Iata("LHR"), new Iata("JFK"), RouteStatus.CANCELLED, 603_000, 603_000, 0, 5_530,
            "wallet.insufficient_funds", Instant.parse("2026-12-11T09:00:00Z"), null);

    static org.springframework.test.web.servlet.request.RequestPostProcessor player() {
        return jwt().jwt(j -> j.subject(PLAYER));
    }

    @Autowired MockMvc mvc;
    @MockBean OpenRouteUseCase openRoute;
    @MockBean CloseRouteUseCase closeRoute;
    @MockBean GetRoutesQuery getRoutes;
    @MockBean QuoteRouteQuery quoteRoute;

    @Test
    void openIs202WithRouteIdStatusAndCostAndUsesOnlyTheTokensPlayer() throws Exception {
        given(openRoute.open(new OpenRouteCommand(PLAYER_ID, new Iata("DXB"), new Iata("LHR")))).willReturn(PENDING);

        mvc.perform(post("/api/network/routes").with(player())
                        .header("X-Player-Id", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"from\":\"dxb\",\"to\":\" LHR \",\"playerId\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.routeId").value(ROUTE_ID.toString()))
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.cost").value(179_370))
                .andExpect(jsonPath("$.grossCost").value(597_900))
                .andExpect(jsonPath("$.discountPercent").value(70))
                .andExpect(jsonPath("$.length()").value(5));
    }

    @Test
    void quoteReturnsTheContractShape() throws Exception {
        given(quoteRoute.quote(PLAYER_ID, new Iata("DXB"), new Iata("LHR"))).willReturn(new RouteQuoteView(
                new Iata("DXB"), new Iata("LHR"), new RouteQuote(5_479, Money.cash(597_900), 60, Money.cash(239_160), 1,
                        51)));

        mvc.perform(get("/api/network/routes/quote").param("from", "dxb").param("to", "LHR").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(8))
                .andExpect(jsonPath("$.from").value("DXB"))
                .andExpect(jsonPath("$.to").value("LHR"))
                .andExpect(jsonPath("$.distanceKm").value(5_479))
                .andExpect(jsonPath("$.grossPrice").value(597_900))
                .andExpect(jsonPath("$.discountPercent").value(60))
                .andExpect(jsonPath("$.price").value(239_160))
                .andExpect(jsonPath("$.routesOpenedAtHub").value(1))
                .andExpect(jsonPath("$.nextDiscountPercent").value(51));
    }

    @Test
    void quoteErrors() throws Exception {
        mvc.perform(get("/api/network/routes/quote").param("from", "DXB").with(player()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("request.invalid"));
        willThrow(new HubRequiredException(new Iata("DXB"))).given(quoteRoute).quote(any(), any(), any());
        mvc.perform(get("/api/network/routes/quote").param("from", "DXB").param("to", "LHR").with(player()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("network.hub_required"));
        willThrow(new TooCloseException(new Iata("DXB"), new Iata("SHJ"), 17, 100))
                .given(quoteRoute).quote(any(), any(), any());
        mvc.perform(get("/api/network/routes/quote").param("from", "DXB").param("to", "SHJ").with(player()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("network.too_close"));
    }

    @Test
    void missingFieldsAndMalformedBodiesAre400() throws Exception {
        mvc.perform(post("/api/network/routes").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"from\":\"DXB\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("request.invalid"));
        mvc.perform(post("/api/network/routes").with(player()).contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("request.invalid"));
        mvc.perform(post("/api/network/routes").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"from\":\"DUBAI\",\"to\":\"LHR\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("network.invalid_iata"));
        verifyNoInteractions(openRoute);
    }

    @Test
    void domainErrorsMapToProblemDetailCodes() throws Exception {
        expectOpenError(new SameAirportException(new Iata("DXB")), 400, "network.same_airport");
        expectOpenError(new HubRequiredException(new Iata("DXB")), 409, "network.hub_required");
        expectOpenError(new TooCloseException(new Iata("DXB"), new Iata("SHJ"), 99, 100), 400, "network.too_close");
        expectOpenError(new AirportNotFoundException(new Iata("XXX")), 404, "network.airport_not_found");
        expectOpenError(new RouteAlreadyExistsException(AirportPair.of(new Iata("DXB"), new Iata("LHR"))), 409,
                "network.route_exists");
        expectOpenError(new AirportsUnavailableException("down"), 503, "network.airports_unavailable");
    }

    void expectOpenError(RuntimeException error, int status, String code) throws Exception {
        willThrow(error).given(openRoute).open(any());
        mvc.perform(post("/api/network/routes").with(player())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"from\":\"DXB\",\"to\":\"LHR\"}"))
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code));
    }

    @Test
    void listReturnsTheContractShape() throws Exception {
        given(getRoutes.listRoutes(PLAYER_ID)).willReturn(List.of(PENDING, CANCELLED));

        mvc.perform(get("/api/network/routes").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].routeId").value(ROUTE_ID.toString()))
                .andExpect(jsonPath("$[0].hubId").value(HUB_ID.toString()))
                .andExpect(jsonPath("$[0].from").value("DXB"))
                .andExpect(jsonPath("$[0].to").value("LHR"))
                .andExpect(jsonPath("$[0].status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$[0].cost").value(179_370))
                .andExpect(jsonPath("$[0].grossCost").value(597_900))
                .andExpect(jsonPath("$[0].discountPercent").value(70))
                .andExpect(jsonPath("$[0].distanceKm").value(5_479))
                .andExpect(jsonPath("$[0].cancelReason").doesNotExist())
                .andExpect(jsonPath("$[0].requestedAt").value("2026-12-11T10:00:00Z"))
                .andExpect(jsonPath("$[0].openedAt").isEmpty())
                .andExpect(jsonPath("$[1].status").value("CANCELLED"))
                .andExpect(jsonPath("$[1].hubId").isEmpty())
                .andExpect(jsonPath("$[1].grossCost").value(603_000))
                .andExpect(jsonPath("$[1].discountPercent").value(0))
                .andExpect(jsonPath("$[1].cancelReason").value("wallet.insufficient_funds"));
    }

    @Test
    void getOneRoute() throws Exception {
        given(getRoutes.getRoute(PLAYER_ID, ROUTE_ID)).willReturn(PENDING);

        mvc.perform(get("/api/network/routes/" + ROUTE_ID).with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.routeId").value(ROUTE_ID.toString()))
                .andExpect(jsonPath("$.distanceKm").value(5_479));
    }

    @Test
    void unknownOrMalformedRouteIdIs404() throws Exception {
        given(getRoutes.getRoute(any(), any())).willThrow(new RouteNotFoundException(ROUTE_ID.toString()));

        mvc.perform(get("/api/network/routes/" + ROUTE_ID).with(player()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("network.route_not_found"));
        mvc.perform(get("/api/network/routes/not-a-uuid").with(player()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("network.route_not_found"));
        mvc.perform(delete("/api/network/routes/not-a-uuid").with(player()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("network.route_not_found"));
        verifyNoInteractions(closeRoute);
    }

    @Test
    void deleteClosesTheRouteWith204() throws Exception {
        mvc.perform(delete("/api/network/routes/" + ROUTE_ID).with(player()))
                .andExpect(status().isNoContent());
        verify(closeRoute).close(PLAYER_ID, ROUTE_ID);
    }

    @Test
    void deleteOfARouteThatIsNotActiveIs409() throws Exception {
        willThrow(new RouteNotActiveException(ROUTE_ID, RouteStatus.PENDING_PAYMENT)).given(closeRoute).close(any(), any());

        mvc.perform(delete("/api/network/routes/" + ROUTE_ID).with(player()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("network.route_not_active"));
    }

    @Test
    void withoutTokenIs401() throws Exception {
        mvc.perform(get("/api/network/routes")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/network/routes").contentType(MediaType.APPLICATION_JSON)
                .content("{\"from\":\"DXB\",\"to\":\"LHR\"}")).andExpect(status().isUnauthorized());
        verifyNoInteractions(openRoute, getRoutes);
    }
}
