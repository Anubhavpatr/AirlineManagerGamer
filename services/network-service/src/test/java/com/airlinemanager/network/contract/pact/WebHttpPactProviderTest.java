package com.airlinemanager.network.contract.pact;

import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.State;
import au.com.dius.pact.provider.junitsupport.filter.InteractionFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import au.com.dius.pact.provider.spring.junit5.MockMvcTestTarget;
import com.airlinemanager.contracttesting.PactDirs;
import com.airlinemanager.network.application.port.in.AuditView;
import com.airlinemanager.network.application.port.in.BuyHubCommand;
import com.airlinemanager.network.application.port.in.BuyHubUseCase;
import com.airlinemanager.network.application.port.in.CloseRouteUseCase;
import com.airlinemanager.network.application.port.in.GetAuditsQuery;
import com.airlinemanager.network.application.port.in.GetHubsQuery;
import com.airlinemanager.network.application.port.in.GetRoutesQuery;
import com.airlinemanager.network.application.port.in.HubQuoteView;
import com.airlinemanager.network.application.port.in.HubView;
import com.airlinemanager.network.application.port.in.OpenRouteCommand;
import com.airlinemanager.network.application.port.in.OpenRouteUseCase;
import com.airlinemanager.network.application.port.in.QuoteRouteQuery;
import com.airlinemanager.network.application.port.in.RequestAuditCommand;
import com.airlinemanager.network.application.port.in.RequestAuditUseCase;
import com.airlinemanager.network.application.port.in.RouteQuoteView;
import com.airlinemanager.network.application.port.in.RouteView;
import com.airlinemanager.network.config.SecurityConfig;
import com.airlinemanager.network.domain.exception.AirportNotFoundException;
import com.airlinemanager.network.domain.exception.AuditNotFoundException;
import com.airlinemanager.network.domain.exception.HubAlreadyExistsException;
import com.airlinemanager.network.domain.exception.HubRequiredException;
import com.airlinemanager.network.domain.exception.RouteAlreadyExistsException;
import com.airlinemanager.network.domain.exception.RouteNotActiveException;
import com.airlinemanager.network.domain.exception.RouteNotFoundException;
import com.airlinemanager.network.domain.exception.SameAirportException;
import com.airlinemanager.network.domain.exception.TooCloseException;
import com.airlinemanager.network.domain.model.AirportPair;
import com.airlinemanager.network.domain.model.AuditId;
import com.airlinemanager.network.domain.model.AuditResult;
import com.airlinemanager.network.domain.model.AuditStatus;
import com.airlinemanager.network.domain.model.Currency;
import com.airlinemanager.network.domain.model.HubId;
import com.airlinemanager.network.domain.model.HubStatus;
import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.Money;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RouteId;
import com.airlinemanager.network.domain.model.RouteQuote;
import com.airlinemanager.network.domain.model.RouteStatus;
import com.airlinemanager.network.domain.model.WeeklyDemand;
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
import static org.mockito.BDDMockito.willThrow;

/**
 * Provider verification of the frontend's pact {@code web-network-service.json} (ADR 0034, round 10 brief P10-b):
 * the real {@code RouteController}, {@code HubController}, {@code AuditController}, {@code ApiExceptionHandler} and
 * security in a {@code @WebMvcTest}, the ports stubbed for the state's player with fixed views.
 * Message interactions of network-service are verified by {@code NetworkMessagePactProviderTest}.
 */
@Tag("pact-provider")
@Provider("network-service")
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
    static final HubId HUB = HubId.of("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e22");
    static final AuditId AUDIT = AuditId.of("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e33");
    static final Instant AT = Instant.parse("2026-12-11T10:00:00Z");
    static final Iata DXB = Iata.parse("DXB");
    static final Iata LHR = Iata.parse("LHR");
    static final Iata JFK = Iata.parse("JFK");
    static final Iata SHJ = Iata.parse("SHJ");
    static final RouteQuote QUOTE = new RouteQuote(5_493, cash(500_000), 10, cash(450_000), 1, 20);

    @Autowired MockMvc mockMvc;
    @MockBean JwtDecoder jwtDecoder;
    @MockBean OpenRouteUseCase openRoute;
    @MockBean CloseRouteUseCase closeRoute;
    @MockBean GetRoutesQuery getRoutes;
    @MockBean QuoteRouteQuery quoteRoute;
    @MockBean GetHubsQuery getHubs;
    @MockBean BuyHubUseCase buyHub;
    @MockBean GetAuditsQuery getAudits;
    @MockBean RequestAuditUseCase requestAudit;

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

    @State(LOGGED_IN + " and has an active route DXB-LHR")
    void activeRoute() {
        RouteView route = route(RouteStatus.ACTIVE, null, AT);
        given(getRoutes.listRoutes(PLAYER)).willReturn(List.of(route));
        given(getRoutes.getRoute(PLAYER, ROUTE)).willReturn(route);
        given(getRoutes.getRoute(PLAYER, RouteId.of("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e99")))
                .willThrow(new RouteNotFoundException("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e99"));
    }

    @State(LOGGED_IN + " and has a cancelled route DXB-LHR")
    void cancelledRoute() {
        given(getRoutes.getRoute(PLAYER, ROUTE)).willReturn(route(RouteStatus.CANCELLED, "wallet.insufficient_funds",
                null));
        willThrow(new RouteNotActiveException(ROUTE, RouteStatus.CANCELLED)).given(closeRoute).close(PLAYER, ROUTE);
    }

    @State(LOGGED_IN + " and has a hub at DXB")
    void hubAtDxb() {
        given(openRoute.open(new OpenRouteCommand(PLAYER, DXB, LHR)))
                .willReturn(route(RouteStatus.PENDING_PAYMENT, null, null));
        given(quoteRoute.quote(PLAYER, DXB, LHR)).willReturn(new RouteQuoteView(DXB, LHR, QUOTE));
        given(getHubs.listHubs(PLAYER)).willReturn(List.of(hub(HubStatus.ACTIVE, DXB, 0, true, AT)));
        given(getHubs.quote(PLAYER, LHR)).willReturn(new HubQuoteView(LHR, 3_000_000, false, 1));
        given(buyHub.buy(new BuyHubCommand(PLAYER, LHR))).willReturn(hub(HubStatus.PENDING_PAYMENT, LHR, 3_000_000,
                false, null));
        given(buyHub.buy(new BuyHubCommand(PLAYER, DXB))).willThrow(new HubAlreadyExistsException(DXB));
        given(requestAudit.request(new RequestAuditCommand(PLAYER, DXB, LHR)))
                .willReturn(audit(AuditStatus.PENDING_PAYMENT, null, null));
    }

    @State(LOGGED_IN + " and cannot open some routes")
    void cannotOpen() {
        given(openRoute.open(new OpenRouteCommand(PLAYER, DXB, DXB))).willThrow(new SameAirportException(DXB));
        given(openRoute.open(new OpenRouteCommand(PLAYER, DXB, Iata.parse("ZZZ"))))
                .willThrow(new AirportNotFoundException(Iata.parse("ZZZ")));
        given(openRoute.open(new OpenRouteCommand(PLAYER, DXB, LHR)))
                .willThrow(new RouteAlreadyExistsException(AirportPair.of(DXB, LHR)));
        given(openRoute.open(new OpenRouteCommand(PLAYER, DXB, SHJ))).willThrow(new TooCloseException(DXB, SHJ, 15, 100));
        given(openRoute.open(new OpenRouteCommand(PLAYER, JFK, Iata.parse("CDG")))).willThrow(new HubRequiredException(JFK));
        given(quoteRoute.quote(PLAYER, JFK, LHR)).willThrow(new HubRequiredException(JFK));
        given(quoteRoute.quote(PLAYER, DXB, SHJ)).willThrow(new TooCloseException(DXB, SHJ, 15, 100));
        given(requestAudit.request(new RequestAuditCommand(PLAYER, JFK, LHR))).willThrow(new HubRequiredException(JFK));
    }

    @State(LOGGED_IN + " and has a hub at LHR waiting for payment")
    void pendingHub() {
        given(getHubs.listHubs(PLAYER)).willReturn(List.of(hub(HubStatus.PENDING_PAYMENT, LHR, 3_000_000, false, null)));
    }

    @State(LOGGED_IN + " and has a completed audit DXB-LHR")
    void completedAudit() {
        given(getAudits.listAudits(PLAYER, DXB, LHR)).willReturn(List.of(audit(AuditStatus.COMPLETED, AT,
                new AuditResult(5_493, 3, 5, 1_840, new WeeklyDemand(1_200, 150, 20), QUOTE))));
        given(getAudits.getAudit(PLAYER, AuditId.of("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e98")))
                .willThrow(new AuditNotFoundException("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e98"));
    }

    @State(LOGGED_IN + " and has an audit DXB-LHR waiting for payment")
    void pendingAudit() {
        given(getAudits.getAudit(PLAYER, AUDIT)).willReturn(audit(AuditStatus.PENDING_PAYMENT, null, null));
    }

    static Money cash(long amount) {
        return new Money(Currency.CASH, amount);
    }

    static RouteView route(RouteStatus status, String cancelReason, Instant openedAt) {
        return new RouteView(ROUTE, HUB, DXB, LHR, status, 450_000, 500_000, 10, 5_493, cancelReason, AT, openedAt);
    }

    static HubView hub(HubStatus status, Iata iata, long price, boolean free, Instant activeAt) {
        return new HubView(HUB, iata, "Dubai International Airport", "Dubai", "AE", status, price, free, 9, 92_000_000,
                1_840, 1, 5_493, null, AT, activeAt);
    }

    static AuditView audit(AuditStatus status, Instant completedAt, AuditResult result) {
        return new AuditView(AUDIT, DXB, LHR, status, 25_000, null, AT, completedAt, result);
    }
}
