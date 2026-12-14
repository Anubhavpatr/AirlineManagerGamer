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
import com.airlinemanager.fleet.application.port.in.AircraftView;
import com.airlinemanager.fleet.application.port.in.AssignAircraftCommand;
import com.airlinemanager.fleet.application.port.in.AssignAircraftUseCase;
import com.airlinemanager.fleet.application.port.in.CheckRequestedView;
import com.airlinemanager.fleet.application.port.in.ConfigureCabinUseCase;
import com.airlinemanager.fleet.application.port.in.GetFleetQuery;
import com.airlinemanager.fleet.application.port.in.GetModelsQuery;
import com.airlinemanager.fleet.application.port.in.GetSaleQuoteQuery;
import com.airlinemanager.fleet.application.port.in.ModelView;
import com.airlinemanager.fleet.application.port.in.OrderAircraftCommand;
import com.airlinemanager.fleet.application.port.in.OrderAircraftUseCase;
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
import com.airlinemanager.fleet.domain.exception.InvalidScheduleException;
import com.airlinemanager.fleet.domain.exception.ModelLockedException;
import com.airlinemanager.fleet.domain.exception.ModelNotFoundException;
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
import com.airlinemanager.fleet.domain.model.AircraftStatus;
import com.airlinemanager.fleet.domain.model.CabinLayout;
import com.airlinemanager.fleet.domain.model.CheckType;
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

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;

/**
 * Provider verification of the frontend's pact {@code web-fleet-service.json} (ADR 0034, round 10 brief P10-b):
 * the real {@code FleetController}, {@code AircraftSaleController}, {@code ApiExceptionHandler} and security in a
 * {@code @WebMvcTest}, the ports stubbed for the state's player with fixed views (models from {@code Fixtures}).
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
    }

    @State(LOGGED_IN + " and sees a model locked by research")
    void lockedModel() {
        AircraftModel m = Fixtures.LONG;
        AircraftModel gated = new AircraftModel(m.id(), m.name(), m.maker(), m.rangeKm(), m.cruiseKmh(), m.category(),
                m.cabinUnits(), m.maxBusiness(), m.maxFirst(), m.price(), m.checkACost(), m.checkDCost(),
                "AIR-" + m.id().code());
        given(models.listModels(PLAYER)).willReturn(List.of(new ModelView(gated, null, null, true)));
    }

    @State(LOGGED_IN + " and cannot order some aircraft")
    void cannotOrder() {
        given(order.order(new OrderAircraftCommand(PLAYER, new AircraftModelId("XX-99"), CABIN)))
                .willThrow(new ModelNotFoundException("No model XX-1"));
        given(order.order(new OrderAircraftCommand(PLAYER, KS40, new CabinLayout(300, 6, 0))))
                .willThrow(new InvalidCabinException("too many seats"));
        given(order.order(new OrderAircraftCommand(PLAYER, new AircraftModelId("NS-260"), CABIN)))
                .willThrow(new ModelLockedException("NS-260", "AIR-NS-260"));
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

    static AircraftView view(AircraftStatus status, Instant deliveredAt, String cancelReason, Instant deliveryDueAt,
                             AircraftView.AssignmentView assignment) {
        return new AircraftView(AIRCRAFT, "KS-40", "Kestrel 40", "AM-7Q2K", status, CABIN, 0, 1, assignment, null,
                1_200_000, ORDERED, deliveredAt, cancelReason, deliveryDueAt, List.of(), null, 0);
    }
}
