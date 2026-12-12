package com.airlinemanager.fleet.adapter.in.web;

import com.airlinemanager.fleet.application.port.in.AircraftView;
import com.airlinemanager.fleet.application.port.in.AssignAircraftUseCase;
import com.airlinemanager.fleet.application.port.in.ConfigureCabinUseCase;
import com.airlinemanager.fleet.application.port.in.GetFleetQuery;
import com.airlinemanager.fleet.application.port.in.GetModelsQuery;
import com.airlinemanager.fleet.application.port.in.GetSaleQuoteQuery;
import com.airlinemanager.fleet.application.port.in.OrderAircraftUseCase;
import com.airlinemanager.fleet.application.port.in.RequestCheckUseCase;
import com.airlinemanager.fleet.application.port.in.ScheduleAircraftUseCase;
import com.airlinemanager.fleet.application.port.in.SaleQuoteView;
import com.airlinemanager.fleet.application.port.in.SaleView;
import com.airlinemanager.fleet.application.port.in.SellAircraftCommand;
import com.airlinemanager.fleet.application.port.in.SellAircraftUseCase;
import com.airlinemanager.fleet.application.port.in.UnassignAircraftUseCase;
import com.airlinemanager.fleet.config.SecurityConfig;
import com.airlinemanager.fleet.domain.exception.AircraftAssignedException;
import com.airlinemanager.fleet.domain.exception.AircraftNotFoundException;
import com.airlinemanager.fleet.domain.exception.AircraftNotInServiceException;
import com.airlinemanager.fleet.domain.exception.PaymentPendingException;
import com.airlinemanager.fleet.domain.exception.SaleValueChangedException;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.AircraftStatus;
import com.airlinemanager.fleet.domain.model.CabinLayout;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.RequestId;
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

/** HTTP contract of the round 6 additions (ADR 0020): sale quote, sale, {@code IN_DELIVERY} with {@code deliveryDueAt}. */
@WebMvcTest(value = {AircraftSaleController.class, FleetController.class}, properties = {
        "app.jwt.secret=test-secret-test-secret-test-secret-123",
        "app.jwt.issuer=airline-manager-auth"
})
@Import(SecurityConfig.class)
class AircraftSaleControllerTest {

    static final String PLAYER = "11111111-1111-1111-1111-111111111111";
    static final PlayerId PLAYER_ID = PlayerId.of(PLAYER);
    static final AircraftId AIRCRAFT_ID = AircraftId.of("22222222-2222-2222-2222-222222222222");
    static final String SALE = "/api/fleet/aircraft/" + AIRCRAFT_ID + "/sale";
    static final Instant ORDERED = Instant.parse("2026-12-11T10:00:00Z");

    @Autowired MockMvc mvc;
    @MockBean GetSaleQuoteQuery quotes;
    @MockBean SellAircraftUseCase sell;
    @MockBean GetModelsQuery models;
    @MockBean OrderAircraftUseCase order;
    @MockBean GetFleetQuery fleet;
    @MockBean ConfigureCabinUseCase cabin;
    @MockBean AssignAircraftUseCase assign;
    @MockBean UnassignAircraftUseCase unassign;
    @MockBean RequestCheckUseCase checks;
    /** FleetController's week endpoint (round 6, ADR 0021): not used here, but the controller needs it. */
    @MockBean ScheduleAircraftUseCase schedule;

    static RequestPostProcessor player() {
        return jwt().jwt(j -> j.subject(PLAYER));
    }

    @Test
    void quote() throws Exception {
        given(quotes.quote(PLAYER_ID, AIRCRAFT_ID)).willReturn(new SaleQuoteView(AIRCRAFT_ID, 840_000, 120_000, 2, 7));

        mvc.perform(get("/api/fleet/aircraft/" + AIRCRAFT_ID + "/sale-quote").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.value").value(840_000))
                .andExpect(jsonPath("$.partsValue").value(120_000))
                .andExpect(jsonPath("$.ageBand").value(2))
                .andExpect(jsonPath("$.wear").value(7));
    }

    @Test
    void quoteOfAnAircraftInDeliveryIsAConflict() throws Exception {
        given(quotes.quote(PLAYER_ID, AIRCRAFT_ID)).willThrow(new AircraftNotInServiceException("in delivery"));

        mvc.perform(get("/api/fleet/aircraft/" + AIRCRAFT_ID + "/sale-quote").with(player()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("fleet.aircraft_not_in_service"));
    }

    @Test
    void saleIsAcceptedWithTheValueAndTheCreditRequestId() throws Exception {
        RequestId requestId = new RequestId(UUID.fromString("44444444-4444-4444-4444-444444444444"));
        given(sell.sell(new SellAircraftCommand(PLAYER_ID, AIRCRAFT_ID, 840_000)))
                .willReturn(new SaleView(AIRCRAFT_ID, 840_500, requestId));

        mvc.perform(post(SALE).with(player()).contentType(MediaType.APPLICATION_JSON).content("{\"minValue\":840000}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.aircraftId").value(AIRCRAFT_ID.toString()))
                .andExpect(jsonPath("$.value").value(840_500))
                .andExpect(jsonPath("$.requestId").value(requestId.toString()));
    }

    @Test
    void domainRefusalsAreConflicts() throws Exception {
        expectConflict(new SaleValueChangedException("worth less now"), "fleet.sale_value_changed");
        expectConflict(new AircraftAssignedException("assigned"), "fleet.aircraft_assigned");
        expectConflict(new PaymentPendingException("pending"), "fleet.payment_pending");
        expectConflict(new AircraftNotInServiceException("sold"), "fleet.aircraft_not_in_service");
    }

    private void expectConflict(RuntimeException e, String code) throws Exception {
        willThrow(e).given(sell).sell(any());
        mvc.perform(post(SALE).with(player()).contentType(MediaType.APPLICATION_JSON).content("{\"minValue\":1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(code));
    }

    @Test
    void unknownOrMalformedAircraftIsNotFound() throws Exception {
        given(sell.sell(any())).willThrow(new AircraftNotFoundException("no"));
        mvc.perform(post(SALE).with(player()).contentType(MediaType.APPLICATION_JSON).content("{\"minValue\":1}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("fleet.aircraft_not_found"));
        mvc.perform(get("/api/fleet/aircraft/nope/sale-quote").with(player()))
                .andExpect(status().isNotFound());
    }

    @Test
    void minValueIsRequiredAndNotNegative() throws Exception {
        mvc.perform(post(SALE).with(player()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("request.invalid"));
        mvc.perform(post(SALE).with(player()).contentType(MediaType.APPLICATION_JSON).content("{\"minValue\":-1}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("request.invalid"));
        verifyNoInteractions(sell);
    }

    @Test
    void withoutATokenNothingHappens() throws Exception {
        mvc.perform(post(SALE).contentType(MediaType.APPLICATION_JSON).content("{\"minValue\":1}"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(sell);
    }

    @Test
    void anAircraftInDeliveryShowsItsDueTime() throws Exception {
        Instant due = ORDERED.plusSeconds(600);
        given(fleet.listAircraft(PLAYER_ID)).willReturn(List.of(new AircraftView(AIRCRAFT_ID, "KS-40", "Kestrel 40",
                "AM-7Q2K", AircraftStatus.IN_DELIVERY, new CabinLayout(30, 6, 0), 0, 1, null, null, 1_200_000,
                ORDERED, null, null, due, List.of(), null, 0)));

        mvc.perform(get("/api/fleet/aircraft").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("IN_DELIVERY"))
                .andExpect(jsonPath("$[0].deliveryDueAt").value("2026-12-11T10:10:00Z"))
                .andExpect(jsonPath("$[0].deliveredAt").isEmpty());
    }
}
