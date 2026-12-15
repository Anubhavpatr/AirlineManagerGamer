package com.airlinemanager.fleet.contract.pact;

import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.State;
import au.com.dius.pact.provider.junitsupport.filter.InteractionFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import au.com.dius.pact.provider.spring.junit5.MockMvcTestTarget;
import com.airlinemanager.contracttesting.PactDirs;
import com.airlinemanager.fleet.application.port.in.AircraftOrderView;
import com.airlinemanager.fleet.application.port.in.AircraftView;
import com.airlinemanager.fleet.application.port.in.AssignAircraftCommand;
import com.airlinemanager.fleet.application.port.in.AssignAircraftUseCase;
import com.airlinemanager.fleet.application.port.in.CheckRequestedView;
import com.airlinemanager.fleet.application.port.in.ConfigureCabinUseCase;
import com.airlinemanager.fleet.application.port.in.GetAircraftOrderQuery;
import com.airlinemanager.fleet.application.port.in.GetFleetQuery;
import com.airlinemanager.fleet.application.port.in.GetModelsQuery;
import com.airlinemanager.fleet.application.port.in.GetOrderQuoteQuery;
import com.airlinemanager.fleet.application.port.in.GetSaleQuoteQuery;
import com.airlinemanager.fleet.application.port.in.ModelView;
import com.airlinemanager.fleet.application.port.in.OrderAircraftCommand;
import com.airlinemanager.fleet.application.port.in.OrderAircraftUseCase;
import com.airlinemanager.fleet.application.port.in.PlaceAircraftOrderCommand;
import com.airlinemanager.fleet.application.port.in.PlaceAircraftOrderUseCase;
import com.airlinemanager.fleet.application.port.in.RequestCheckUseCase;
import com.airlinemanager.fleet.application.port.in.SaleQuoteView;
import com.airlinemanager.fleet.application.port.in.SaleView;
import com.airlinemanager.fleet.application.port.in.ScheduleAircraftCommand;
import com.airlinemanager.fleet.application.port.in.ScheduleAircraftUseCase;
import com.airlinemanager.fleet.application.port.in.SellAircraftCommand;
import com.airlinemanager.fleet.application.port.in.SellAircraftUseCase;
import com.airlinemanager.fleet.application.port.in.UnassignAircraftUseCase;
import com.airlinemanager.fleet.config.SecurityConfig;
import com.airlinemanager.fleet.domain.Fixtures;
import com.airlinemanager.fleet.domain.exception.AircraftAssignedException;
import com.airlinemanager.fleet.domain.exception.AircraftNotFoundException;
import com.airlinemanager.fleet.domain.exception.AircraftNotInServiceException;
import com.airlinemanager.fleet.domain.exception.AircraftWornOutException;
import com.airlinemanager.fleet.domain.exception.CheckNotNeededException;
import com.airlinemanager.fleet.domain.exception.InvalidCabinException;
import com.airlinemanager.fleet.domain.exception.InvalidQuantityException;
import com.airlinemanager.fleet.domain.exception.InvalidScheduleException;
import com.airlinemanager.fleet.domain.exception.ModelLockedException;
import com.airlinemanager.fleet.domain.exception.ModelNotFoundException;
import com.airlinemanager.fleet.domain.exception.OrderNotFoundException;
import com.airlinemanager.fleet.domain.exception.OutOfRangeException;
import com.airlinemanager.fleet.domain.exception.PaymentPendingException;
import com.airlinemanager.fleet.domain.exception.RouteNotActiveException;
import com.airlinemanager.fleet.domain.exception.RunwayTooShortException;
import com.airlinemanager.fleet.domain.exception.SaleValueChangedException;
import com.airlinemanager.fleet.domain.exception.ScheduleOverlapException;
import com.airlinemanager.fleet.domain.exception.WeeklyHoursExceededException;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.AircraftModel;
import com.airlinemanager.fleet.domain.model.AircraftModelId;
import com.airlinemanager.fleet.domain.model.AircraftOrder;
import com.airlinemanager.fleet.domain.model.AircraftOrderId;
import com.airlinemanager.fleet.domain.model.AircraftStatus;
import com.airlinemanager.fleet.domain.model.CabinLayout;
import com.airlinemanager.fleet.domain.model.CheckType;
import com.airlinemanager.fleet.domain.model.OrderQuote;
import com.airlinemanager.fleet.domain.model.Money;
import com.airlinemanager.fleet.domain.model.OrderStatus;
import com.airlinemanager.fleet.domain.model.RunwayCategory;
import com.airlinemanager.fleet.domain.model.PurchaseDiscount;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.RequestId;
import com.airlinemanager.fleet.domain.model.RouteId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;

/**
 * Provider verification of the frontend's pact {@code web-fleet-service.json} (ADR 0034, round 10 brief P10-b):
 * the real {@code FleetController}, {@code AircraftSaleController}, {@code ApiExceptionHandler} and security in a
 * {@code @WebMvcTest}, the ports stubbed for the state's player with fixed views (models from {@code Fixtures}).
 *
 * <p>Orders (round 11, ADR 0039): the frontend agent chooses the example values, so the order ports answer from
 * the request's own arguments: a quote and an accepted order are priced by the real {@link OrderQuote} with the
 * base cap and the {@code Fixtures} model of the id ({@code KS-40} for an unknown one), the order id in a path
 * is echoed, and the error states throw for the frozen error cases.
 * Message interactions of fleet-service are verified by {@code FleetMessagePactProviderTest}.
 */
@Tag("pact-provider")
@Provider("fleet-service")
@PactFolder(PactDirs.FROM_SERVICE)
@PactFilter(value = "Synchronous/HTTP", filter = InteractionFilter.ByInteractionType.class)
@WebMvcTest(properties = {
        "app.jwt.secret=test-secret-test-secret-test-secret-123",
        "app.jwt.issuer=airline-manager-auth"
})
@Import(SecurityConfig.class)
class WebHttpPactProviderTest {

    static final String PLAYER_ID = "11111111-2222-4333-8444-555555555555";
    static final PlayerId PLAYER = PlayerId.of(PLAYER_ID);
    static final String LOGGED_IN = "player " + PLAYER_ID + " is logged in";
    static final AircraftId AIRCRAFT = AircraftId.of("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e88");
    static final RouteId ROUTE = RouteId.of("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e11");
    static final Instant ORDERED = Instant.parse("2026-12-11T10:00:00Z");
    static final CabinLayout CABIN = new CabinLayout(30, 6, 0);
    static final AircraftModelId KS40 = new AircraftModelId("KS-40");
    static final AircraftView IN_SERVICE = new AircraftView(AIRCRAFT, "KS-40", "Kestrel 40", "AM-7Q2K",
            AircraftStatus.IN_SERVICE, CABIN, 16, 2, new AircraftView.AssignmentView(ROUTE, 49), CheckType.A, 1_200_000,
            ORDERED, ORDERED.plusSeconds(5), null, null, List.of(0, 204), 204L, 9_916);

    @Autowired MockMvc mockMvc;
    @MockBean JwtDecoder jwtDecoder;
    @MockBean GetModelsQuery models;
    @MockBean OrderAircraftUseCase order;
    @MockBean GetFleetQuery fleet;
    @MockBean ConfigureCabinUseCase cabin;
    @MockBean AssignAircraftUseCase assign;
    @MockBean UnassignAircraftUseCase unassign;
    @MockBean RequestCheckUseCase checks;
    @MockBean ScheduleAircraftUseCase schedule;
    @MockBean GetSaleQuoteQuery quotes;
    @MockBean SellAircraftUseCase sell;
    @MockBean GetOrderQuoteQuery orderQuotes;
    @MockBean PlaceAircraftOrderUseCase placeOrder;
    @MockBean GetAircraftOrderQuery orders;

    @BeforeEach
    void target(PactVerificationContext context) {
        given(jwtDecoder.decode(anyString())).willAnswer(invocation -> Jwt.withTokenValue(invocation.getArgument(0))
                .header("alg", "HS256").subject(PLAYER_ID).build());
        context.setTarget(new MockMvcTestTarget(mockMvc));
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void verify(PactVerificationContext context) {
        context.verifyInteraction();
    }

    @State(LOGGED_IN + " and sees the catalogue")
    void catalogue() {
        given(models.listModels(PLAYER)).willReturn(List.of(new ModelView(Fixtures.SMALL, null, null)));
        given(models.listModelsFor(PLAYER, ROUTE)).willReturn(List.of(new ModelView(Fixtures.SMALL, true, 11)));
        given(order.order(new OrderAircraftCommand(PLAYER, KS40, CABIN))).willReturn(view(AircraftStatus.PENDING_PAYMENT,
                null, null, null, null));
        quotesAndOrdersAccepted();
        given(orders.getOrder(eq(PLAYER), any())).willAnswer(invocation -> {
            throw new OrderNotFoundException("Order " + invocation.getArgument(1) + " not found");
        });
    }

    @State(LOGGED_IN + " and sees a model locked by research")
    void lockedModel() {
        AircraftModel m = Fixtures.LONG;
        AircraftModel gated = new AircraftModel(m.id(), m.name(), m.maker(), m.rangeKm(), m.cruiseKmh(), m.category(),
                m.cabinUnits(), m.maxBusiness(), m.maxFirst(), m.price(), m.checkACost(), m.checkDCost(),
                "AIR-" + m.id().code());
        given(models.listModels(PLAYER)).willReturn(List.of(new ModelView(gated, null, null, true)));
        given(orderQuotes.quote(eq(PLAYER), any(), any())).willAnswer(invocation -> {
            throw locked(invocation.getArgument(1));
        });
        given(placeOrder.place(any())).willAnswer(invocation -> {
            throw locked(invocation.<PlaceAircraftOrderCommand>getArgument(0).modelId());
        });
    }

    // --- round 13 (cargo upstream agent, brief U-g): freighters ---

    @State(LOGGED_IN + " and sees a freighter in the catalogue")
    void freighterInTheCatalogue() {
        AircraftModel kf20 = new AircraftModel(new AircraftModelId("KF-20"), "Kestrel 20F", "Kestrel Aerospace", 2200,
                560, new RunwayCategory(3), 0, 0, 0, Money.cash(1_500_000), Money.cash(22_000), Money.cash(150_000),
                "CRG-KF-20", 20);
        given(models.listModels(PLAYER)).willReturn(List.of(new ModelView(Fixtures.SMALL, null, null),
                new ModelView(kf20, null, null, true), new ModelView(Fixtures.FREIGHTER, null, null, true)));
    }

    @State(LOGGED_IN + " and has a freighter in service on route DXB-LHR")
    void freighterInService() {
        AircraftView freighter = new AircraftView(AIRCRAFT, "AF-60", "Aerolis Hauler 60", "AM-7Q2K",
                AircraftStatus.IN_SERVICE, Fixtures.NO_SEATS, 16, 2, new AircraftView.AssignmentView(ROUTE, 2), null,
                4_800_000, ORDERED, ORDERED.plusSeconds(5), null, null, List.of(204, 5_000), 946L, 1_877, 60);
        given(fleet.listAircraft(PLAYER)).willReturn(List.of(freighter));
        given(fleet.getAircraft(PLAYER, AIRCRAFT)).willReturn(freighter);
    }

    @State(LOGGED_IN + " and cannot order some aircraft")
    void cannotOrder() {
        given(order.order(new OrderAircraftCommand(PLAYER, new AircraftModelId("XX-99"), CABIN)))
                .willThrow(new ModelNotFoundException("No model XX-1"));
        given(order.order(new OrderAircraftCommand(PLAYER, KS40, new CabinLayout(300, 6, 0))))
                .willThrow(new InvalidCabinException("too many seats"));
        given(order.order(new OrderAircraftCommand(PLAYER, new AircraftModelId("NS-260"), CABIN)))
                .willThrow(new ModelLockedException("NS-260", "AIR-NS-260"));
        // Orders: a quantity outside 1..10 (fleet.invalid_quantity), a cabin that does not fit (fleet.invalid_cabin).
        given(orderQuotes.quote(eq(PLAYER), any(), any())).willAnswer(invocation -> {
            PurchaseDiscount.requireQuantity(invocation.getArgument(2));
            return quote(invocation.getArgument(1), invocation.getArgument(2));
        });
        given(placeOrder.place(any())).willAnswer(invocation -> {
            PlaceAircraftOrderCommand c = invocation.getArgument(0);
            PurchaseDiscount.requireQuantity(c.quantity());
            c.cabin().requireFits(model(c.modelId()).snapshot());
            return orderView(c, OrderStatus.PAYMENT_PENDING, 0);
        });
    }

    @State(LOGGED_IN + " and has an order being paid")
    void orderBeingPaid() {
        quotesAndOrdersAccepted();
        given(orders.getOrder(eq(PLAYER), any())).willAnswer(invocation ->
                storedOrder(invocation.getArgument(1), OrderStatus.PAYMENT_PENDING, 0));
    }

    @State(LOGGED_IN + " and has a completed order")
    void completedOrder() {
        quotesAndOrdersAccepted();
        given(orders.getOrder(eq(PLAYER), any())).willAnswer(invocation ->
                storedOrder(invocation.getArgument(1), OrderStatus.COMPLETED, ORDER_QUANTITY));
    }

    // --- round 12 part 2 (finance agent, P12): one state per order status the screen distinguishes (brief M-e) ---

    @State(LOGGED_IN + " and has a paid order")
    void paidOrder() {
        quotesAndOrdersAccepted();
        given(orders.getOrder(eq(PLAYER), any())).willAnswer(invocation ->
                storedOrder(invocation.getArgument(1), OrderStatus.PAID, 0));
    }

    @State(LOGGED_IN + " and has a rejected order")
    void rejectedOrder() {
        quotesAndOrdersAccepted();
        given(orders.getOrder(eq(PLAYER), any())).willAnswer(invocation ->
                storedOrder(invocation.getArgument(1), OrderStatus.REJECTED, 0));
    }

    @State(LOGGED_IN + " and has a timed-out order")
    void timedOutOrder() {
        quotesAndOrdersAccepted();
        given(orders.getOrder(eq(PLAYER), any())).willAnswer(invocation ->
                storedOrder(invocation.getArgument(1), OrderStatus.TIMED_OUT, 0));
    }

    @State(LOGGED_IN + " and has an aircraft in service on route DXB-LHR")
    void inService() {
        given(fleet.listAircraft(PLAYER)).willReturn(List.of(IN_SERVICE));
        given(fleet.getAircraft(PLAYER, AIRCRAFT)).willReturn(IN_SERVICE);
        given(fleet.getAircraft(PLAYER, AircraftId.of("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e97")))
                .willThrow(new AircraftNotFoundException("not yours"));
        given(cabin.configureCabin(PLAYER, AIRCRAFT, CABIN)).willReturn(IN_SERVICE);
        given(assign.assign(new AssignAircraftCommand(PLAYER, AIRCRAFT, ROUTE, 49))).willReturn(IN_SERVICE);
        given(schedule.schedule(new ScheduleAircraftCommand(PLAYER, AIRCRAFT, ROUTE, List.of(0, 204))))
                .willReturn(IN_SERVICE);
        given(checks.requestCheck(PLAYER, AIRCRAFT, CheckType.A)).willReturn(new CheckRequestedView(AIRCRAFT,
                CheckType.A, 12_000));
        given(quotes.quote(PLAYER, AIRCRAFT)).willReturn(new SaleQuoteView(AIRCRAFT, 840_000, 120_000, 2, 16));
        given(sell.sell(new SellAircraftCommand(PLAYER, AIRCRAFT, 840_000))).willReturn(new SaleView(AIRCRAFT, 840_000,
                RequestId.of("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e55")));
    }

    @State(LOGGED_IN + " and has an aircraft in delivery")
    void inDelivery() {
        given(fleet.getAircraft(PLAYER, AIRCRAFT)).willReturn(view(AircraftStatus.IN_DELIVERY, null, null,
                ORDERED.plusSeconds(600), null));
    }

    @State(LOGGED_IN + " and has a cancelled order")
    void cancelled() {
        given(fleet.getAircraft(PLAYER, AIRCRAFT)).willReturn(view(AircraftStatus.CANCELLED, null,
                "wallet.insufficient_funds", null, null));
    }

    @State(LOGGED_IN + " and cannot change some things on its aircraft")
    void cannotChange() {
        given(cabin.configureCabin(PLAYER, AIRCRAFT, new CabinLayout(300, 6, 0)))
                .willThrow(new InvalidCabinException("too many seats"));
        given(cabin.configureCabin(PLAYER, AIRCRAFT, new CabinLayout(20, 6, 0)))
                .willThrow(new AircraftNotInServiceException("not in service"));
        given(cabin.configureCabin(PLAYER, AIRCRAFT, new CabinLayout(10, 6, 0)))
                .willThrow(new PaymentPendingException("a payment is pending"));
        given(assign.assign(new AssignAircraftCommand(PLAYER, AIRCRAFT, ROUTE, 1)))
                .willThrow(new OutOfRangeException("too far"));
        given(assign.assign(new AssignAircraftCommand(PLAYER, AIRCRAFT, ROUTE, 2)))
                .willThrow(new RunwayTooShortException("runway"));
        given(assign.assign(new AssignAircraftCommand(PLAYER, AIRCRAFT, ROUTE, 99)))
                .willThrow(new WeeklyHoursExceededException("too many"));
        given(assign.assign(new AssignAircraftCommand(PLAYER, AIRCRAFT, ROUTE, 3)))
                .willThrow(new RouteNotActiveException("closed"));
        given(assign.assign(new AssignAircraftCommand(PLAYER, AIRCRAFT, ROUTE, 4)))
                .willThrow(new AircraftWornOutException("worn"));
        given(schedule.schedule(new ScheduleAircraftCommand(PLAYER, AIRCRAFT, ROUTE, List.of(0, 100))))
                .willThrow(new ScheduleOverlapException("overlap"));
        given(schedule.schedule(new ScheduleAircraftCommand(PLAYER, AIRCRAFT, ROUTE, List.of())))
                .willThrow(new InvalidScheduleException("empty week"));
        given(checks.requestCheck(PLAYER, AIRCRAFT, CheckType.D)).willThrow(new CheckNotNeededException("barely worn"));
        given(sell.sell(new SellAircraftCommand(PLAYER, AIRCRAFT, 1))).willThrow(new AircraftAssignedException("flies"));
        given(sell.sell(new SellAircraftCommand(PLAYER, AIRCRAFT, 900_000)))
                .willThrow(new SaleValueChangedException("value changed"));
    }

    /** The quantity of the stored example orders of the order states. */
    static final int ORDER_QUANTITY = 3;

    /** Quotes and orders are accepted and priced from the request (the base cap, as a new player has it). */
    void quotesAndOrdersAccepted() {
        given(orderQuotes.quote(eq(PLAYER), any(), any())).willAnswer(invocation ->
                quote(invocation.getArgument(1), invocation.getArgument(2)));
        given(placeOrder.place(any())).willAnswer(invocation ->
                orderView(invocation.getArgument(0), OrderStatus.PAYMENT_PENDING, 0));
    }

    static AircraftModel model(AircraftModelId id) {
        return id.equals(Fixtures.LONG.id()) ? Fixtures.LONG : Fixtures.SMALL;
    }

    static OrderQuote quote(AircraftModelId id, Integer quantity) {
        AircraftModel m = model(id);
        return OrderQuote.of(m, PurchaseDiscount.requireQuantity(quantity), PurchaseDiscount.BASE_CAP_BP);
    }

    static AircraftOrderView orderView(PlaceAircraftOrderCommand c, OrderStatus status, int created) {
        return order(AircraftOrderId.of("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e66"), c.modelId(), c.cabin(),
                PurchaseDiscount.requireQuantity(c.quantity()), status, created);
    }

    static AircraftOrderView storedOrder(AircraftOrderId id, OrderStatus status, int created) {
        return order(id, KS40, CABIN, ORDER_QUANTITY, status, created);
    }

    /** A real order moved to {@code status} with {@code created} aircraft (a completed one: all), with its v5 ids. */
    static AircraftOrderView order(AircraftOrderId id, AircraftModelId modelId, CabinLayout cabin, int quantity,
                                   OrderStatus status, int created) {
        AircraftOrder placed = AircraftOrder.place(id, PLAYER, model(modelId), cabin, quantity,
                PurchaseDiscount.BASE_CAP_BP, RequestId.of("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e77"), ORDERED);
        boolean answered = status != OrderStatus.PAYMENT_PENDING;
        AircraftOrder o = AircraftOrder.restore(placed.id(), PLAYER, placed.modelId(), placed.cabin(), quantity,
                placed.unitPrice(), placed.discountBp(), placed.total(), placed.requestId(),
                status == OrderStatus.COMPLETED ? OrderStatus.PAID : status, 0, ORDERED,
                answered ? ORDERED.plusSeconds(5) : null, null);
        int aircraft = status == OrderStatus.COMPLETED ? quantity : created;
        for (int n = 0; n < aircraft; n++) {
            o.recordAircraftCreated(o.nextAircraftId());
        }
        return AircraftOrderView.of(o);
    }

    static ModelLockedException locked(AircraftModelId id) {
        return new ModelLockedException(id.code(), "AIR-" + id.code());
    }

    static AircraftView view(AircraftStatus status, Instant deliveredAt, String cancelReason, Instant deliveryDueAt,
                             AircraftView.AssignmentView assignment) {
        return new AircraftView(AIRCRAFT, "KS-40", "Kestrel 40", "AM-7Q2K", status, CABIN, 0, 1, assignment, null,
                1_200_000, ORDERED, deliveredAt, cancelReason, deliveryDueAt, List.of(), null, 0);
    }
}
