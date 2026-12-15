package com.airlinemanager.cargo.contract.pact;

import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.State;
import au.com.dius.pact.provider.junitsupport.filter.InteractionFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import com.airlinemanager.cargo.application.port.in.ChangeCargoServiceUseCase;
import com.airlinemanager.cargo.application.port.in.ChangeRateUseCase;
import com.airlinemanager.cargo.application.port.in.GetCargoQuery;
import com.airlinemanager.cargo.config.SecurityConfig;
import com.airlinemanager.cargo.domain.model.AircraftId;
import com.airlinemanager.cargo.domain.model.CargoDay;
import com.airlinemanager.cargo.domain.model.PlayerId;
import com.airlinemanager.cargo.domain.model.RouteId;
import com.airlinemanager.cargo.domain.model.WalletAnswer;
import com.airlinemanager.cargo.support.CargoHarness;
import com.airlinemanager.contracttesting.PactDirs;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import au.com.dius.pact.provider.spring.junit5.MockMvcTestTarget;

/**
 * Provider verification of the frontend's pact {@code web-cargo-service.json} (ADR 0034, round 13 brief C-f): the real
 * {@code CargoController}, {@code ApiExceptionHandler} and security in a {@code @WebMvcTest}. The ports run the real
 * use cases on in-memory ports ({@link CargoHarness}), so every state answers every request as the service would. The
 * route DXB-LHR has the id {@link #ROUTE}.
 */
@Tag("pact-provider")
@Provider("cargo-service")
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
    static final RouteId ROUTE = RouteId.of("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e11");
    static final AircraftId AIRCRAFT = AircraftId.of("dddddddd-eeee-ffff-0000-111111111111");

    @Autowired MockMvc mockMvc;
    @MockBean JwtDecoder jwtDecoder;
    @MockBean GetCargoQuery query;
    @MockBean ChangeRateUseCase changeRate;
    @MockBean ChangeCargoServiceUseCase changeService;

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

    void serve(CargoHarness h) {
        given(query.cargo(any())).willAnswer(i -> h.query.cargo(i.getArgument(0)));
        given(query.services(any())).willAnswer(i -> h.query.services(i.getArgument(0)));
        given(query.results(any(), anyInt())).willAnswer(i -> h.query.results(i.getArgument(0), i.getArgument(1)));
        given(changeRate.changeRate(any(), anyString(), any()))
                .willAnswer(i -> h.rates.changeRate(i.getArgument(0), i.getArgument(1), i.getArgument(2)));
        given(changeService.change(any(), anyString(), any()))
                .willAnswer(i -> h.settings.change(i.getArgument(0), i.getArgument(1), i.getArgument(2)));
    }

    /** Cargo unlocked, DXB-LHR open with one 60 t freighter, on the first game day at 00:00. */
    static CargoHarness cargo() {
        return CargoHarness.started().unlock(PLAYER).route(PLAYER, ROUTE, "DXB", "LHR")
                .freighter(PLAYER, ROUTE, AIRCRAFT);
    }

    static CargoDay settled(CargoHarness h) {
        h.settle(PLAYER);
        return h.query.results(PLAYER, 1).get(0);
    }

    @State(LOGGED_IN + " and has not unlocked cargo")
    void locked() {
        serve(CargoHarness.started().route(PLAYER, ROUTE, "DXB", "LHR"));
    }

    @State(LOGGED_IN + " and has cargo on route DXB-LHR")
    void cargoOnOneRoute() {
        serve(cargo());
    }

    @State(LOGGED_IN + " and changed the cargo rate of DXB-LHR today")
    void rateChangedToday() {
        CargoHarness h = cargo();
        h.rates.changeRate(PLAYER, ROUTE.toString(), 700L);
        serve(h);
    }

    @State(LOGGED_IN + " and changed PRIORITY_RAMP today")
    void serviceChangedToday() {
        CargoHarness h = cargo();
        h.settings.change(PLAYER, "PRIORITY_RAMP", 1);
        serve(h);
    }

    /** BONDED_WAREHOUSE at +1 since yesterday: the penalty is in force and nothing is waiting. */
    @State(LOGGED_IN + " and has a specialised cargo service")
    void specialised() {
        CargoHarness h = cargo();
        h.settings.change(PLAYER, "BONDED_WAREHOUSE", 1);
        serve(h.at(1, "00:00"));
    }

    @State(LOGGED_IN + " and has a settled cargo day")
    void settledDay() {
        CargoHarness h = cargo().at(1, "00:00");
        h.answer(WalletAnswer.CREDITED, settled(h));
        serve(h);
    }

    /** At twice the reference rate nobody ships: the flights cost more than the empty holds earn. */
    @State(LOGGED_IN + " and has an unpaid cargo day")
    void unpaidDay() {
        CargoHarness h = cargo();
        h.rates.changeRate(PLAYER, ROUTE.toString(), 1_218L);
        h.at(2, "00:00");
        h.answer(WalletAnswer.DEBIT_REJECTED, settled(h));
        serve(h);
    }

    @State(LOGGED_IN + " and has a cargo day being paid")
    void dayBeingPaid() {
        CargoHarness h = cargo().at(1, "00:00");
        settled(h);
        serve(h);
    }

    @State(LOGGED_IN + " and has no game day yet")
    void noGameDay() {
        serve(CargoHarness.notStarted().unlock(PLAYER).route(PLAYER, ROUTE, "DXB", "LHR")
                .freighter(PLAYER, ROUTE, AIRCRAFT));
    }
}
