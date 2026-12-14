package com.airlinemanager.fleet.adapter.in.web;

import com.airlinemanager.fleet.application.port.in.AircraftOrderView;
import com.airlinemanager.fleet.application.port.in.GetAircraftOrderQuery;
import com.airlinemanager.fleet.application.port.in.GetOrderQuoteQuery;
import com.airlinemanager.fleet.application.port.in.PlaceAircraftOrderCommand;
import com.airlinemanager.fleet.application.port.in.PlaceAircraftOrderUseCase;
import com.airlinemanager.fleet.config.SecurityConfig;
import com.airlinemanager.fleet.domain.exception.InvalidCabinException;
import com.airlinemanager.fleet.domain.exception.InvalidQuantityException;
import com.airlinemanager.fleet.domain.exception.ModelLockedException;
import com.airlinemanager.fleet.domain.exception.ModelNotFoundException;
import com.airlinemanager.fleet.domain.exception.OrderNotFoundException;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.AircraftModelId;
import com.airlinemanager.fleet.domain.model.AircraftOrderId;
import com.airlinemanager.fleet.domain.model.CabinLayout;
import com.airlinemanager.fleet.domain.model.OrderQuote;
import com.airlinemanager.fleet.domain.model.OrderStatus;
import com.airlinemanager.fleet.domain.model.PlayerId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Round 11 brief F-c: the three order endpoints, their bodies, codes and error codes (ADR 0039). */
@WebMvcTest(value = AircraftOrderController.class, properties = {
        "app.jwt.secret=test-secret-test-secret-test-secret-123",
        "app.jwt.issuer=airline-manager-auth"
})
@Import(SecurityConfig.class)
class AircraftOrderControllerTest {

    static final String PLAYER = "11111111-1111-1111-1111-111111111111";
    static final PlayerId PLAYER_ID = PlayerId.of(PLAYER);
    static final AircraftModelId KS40 = new AircraftModelId("KS-40");
    static final AircraftOrderId ORDER = AircraftOrderId.of("44444444-4444-4444-4444-444444444444");
    static final AircraftId A1 = AircraftId.of("55555555-5555-5555-5555-555555555551");

    static RequestPostProcessor player() {
        return jwt().jwt(j -> j.subject(PLAYER));
    }

    @Autowired MockMvc mvc;
    @MockBean GetOrderQuoteQuery quotes;
    @MockBean PlaceAircraftOrderUseCase place;
    @MockBean GetAircraftOrderQuery orders;

    @Test
    void quoteIs200WithThePriceAndTheCap() throws Exception {
        given(quotes.quote(PLAYER_ID, KS40, 3)).willReturn(new OrderQuote(KS40, 3, 1_200_000, 300, 1_164_000,
                3_492_000, 600));

        mvc.perform(get("/api/fleet/orders/quote").param("modelId", "ks-40").param("quantity", "3").with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.modelId").value("KS-40"))
                .andExpect(jsonPath("$.quantity").value(3))
                .andExpect(jsonPath("$.listPrice").value(1_200_000))
                .andExpect(jsonPath("$.discountBp").value(300))
                .andExpect(jsonPath("$.unitPrice").value(1_164_000))
                .andExpect(jsonPath("$.total").value(3_492_000))
                .andExpect(jsonPath("$.capBp").value(600));
    }

    @Test
    void quoteErrors() throws Exception {
        given(quotes.quote(eq(PLAYER_ID), eq(KS40), eq(11))).willThrow(new InvalidQuantityException("1..10"));
        given(quotes.quote(eq(PLAYER_ID), eq(KS40), isNull())).willThrow(new InvalidQuantityException("missing"));
        given(quotes.quote(eq(PLAYER_ID), eq(new AircraftModelId("XX-99")), any()))
                .willThrow(new ModelNotFoundException("no"));
        given(quotes.quote(eq(PLAYER_ID), eq(new AircraftModelId("NS-260")), any()))
                .willThrow(new ModelLockedException("NS-260", "AIR-NS-260"));

        mvc.perform(get("/api/fleet/orders/quote").param("modelId", "KS-40").param("quantity", "11").with(player()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("fleet.invalid_quantity"));
        mvc.perform(get("/api/fleet/orders/quote").param("modelId", "KS-40").with(player()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("fleet.invalid_quantity"));
        mvc.perform(get("/api/fleet/orders/quote").param("modelId", "KS-40").param("quantity", "three")
                        .with(player()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("fleet.invalid_quantity"));
        mvc.perform(get("/api/fleet/orders/quote").param("modelId", "XX-99").param("quantity", "2").with(player()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("fleet.model_not_found"));
        mvc.perform(get("/api/fleet/orders/quote").param("modelId", "not a model").param("quantity", "2")
                        .with(player()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("fleet.model_not_found"));
        mvc.perform(get("/api/fleet/orders/quote").param("modelId", "NS-260").param("quantity", "2").with(player()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("fleet.model_locked"))
                .andExpect(jsonPath("$.unlockResearchId").value("AIR-NS-260"));
    }

    @Test
    void anOrderIs202PaymentPendingAndUsesOnlyTheTokensPlayer() throws Exception {
        given(place.place(new PlaceAircraftOrderCommand(PLAYER_ID, KS40, new CabinLayout(30, 6, 0), 3)))
                .willReturn(new AircraftOrderView(ORDER, "KS-40", 3, 1_164_000, 300, 3_492_000,
                        OrderStatus.PAYMENT_PENDING, 0, List.of()));

        mvc.perform(post("/api/fleet/orders").with(player()).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"modelId":"KS-40","economy":30,"business":6,"first":0,"quantity":3,
                                 "playerId":"99999999-9999-9999-9999-999999999999"}"""))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.orderId").value(ORDER.toString()))
                .andExpect(jsonPath("$.modelId").value("KS-40"))
                .andExpect(jsonPath("$.quantity").value(3))
                .andExpect(jsonPath("$.unitPrice").value(1_164_000))
                .andExpect(jsonPath("$.discountBp").value(300))
                .andExpect(jsonPath("$.total").value(3_492_000))
                .andExpect(jsonPath("$.status").value("PAYMENT_PENDING"))
                .andExpect(jsonPath("$.created").value(0))
                .andExpect(jsonPath("$.aircraftIds").isEmpty());
    }

    @Test
    void orderErrors() throws Exception {
        given(place.place(new PlaceAircraftOrderCommand(PLAYER_ID, KS40, new CabinLayout(30, 6, 0), 11)))
                .willThrow(new InvalidQuantityException("1..10"));
        given(place.place(new PlaceAircraftOrderCommand(PLAYER_ID, KS40, new CabinLayout(30, 6, 0), null)))
                .willThrow(new InvalidQuantityException("missing"));
        given(place.place(new PlaceAircraftOrderCommand(PLAYER_ID, KS40, new CabinLayout(300, 6, 0), 2)))
                .willThrow(new InvalidCabinException("too many seats"));
        given(place.place(new PlaceAircraftOrderCommand(PLAYER_ID, new AircraftModelId("XX-99"),
                new CabinLayout(30, 6, 0), 2))).willThrow(new ModelNotFoundException("no"));
        given(place.place(new PlaceAircraftOrderCommand(PLAYER_ID, new AircraftModelId("NS-260"),
                new CabinLayout(30, 6, 0), 2))).willThrow(new ModelLockedException("NS-260", "AIR-NS-260"));

        expect("{\"modelId\":\"KS-40\",\"economy\":30,\"business\":6,\"first\":0,\"quantity\":11}", 400,
                "fleet.invalid_quantity");
        expect("{\"modelId\":\"KS-40\",\"economy\":30,\"business\":6,\"first\":0}", 400, "fleet.invalid_quantity");
        expect("{\"modelId\":\"KS-40\",\"economy\":300,\"business\":6,\"first\":0,\"quantity\":2}", 400,
                "fleet.invalid_cabin");
        expect("{\"modelId\":\"KS-40\",\"economy\":-1,\"business\":6,\"first\":0,\"quantity\":2}", 400,
                "fleet.invalid_cabin");
        expect("{\"modelId\":\"XX-99\",\"economy\":30,\"business\":6,\"first\":0,\"quantity\":2}", 404,
                "fleet.model_not_found");
        expect("{\"modelId\":\"NS-260\",\"economy\":30,\"business\":6,\"first\":0,\"quantity\":2}", 409,
                "fleet.model_locked");
        expect("{\"economy\":30,\"business\":6,\"first\":0,\"quantity\":2}", 400, "request.invalid");
        expect("not json", 400, "request.invalid");
    }

    void expect(String body, int status, String code) throws Exception {
        mvc.perform(post("/api/fleet/orders").with(player()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    @Test
    void anOrderIsReadWithItsAircraftSoFar() throws Exception {
        given(orders.getOrder(PLAYER_ID, ORDER)).willReturn(new AircraftOrderView(ORDER, "KS-40", 3, 1_164_000, 300,
                3_492_000, OrderStatus.PAID, 1, List.of(A1)));

        mvc.perform(get("/api/fleet/orders/" + ORDER).with(player()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.created").value(1))
                .andExpect(jsonPath("$.aircraftIds[0]").value(A1.toString()));
    }

    @Test
    void unknownOrMalformedOrderIdsAre404() throws Exception {
        given(orders.getOrder(PLAYER_ID, ORDER)).willThrow(new OrderNotFoundException("not yours"));

        mvc.perform(get("/api/fleet/orders/" + ORDER).with(player()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("fleet.order_not_found"));
        mvc.perform(get("/api/fleet/orders/nope").with(player()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("fleet.order_not_found"));
    }

    @Test
    void withoutATokenIs401() throws Exception {
        mvc.perform(get("/api/fleet/orders/quote").param("modelId", "KS-40").param("quantity", "2"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(quotes, place, orders);
    }
}
