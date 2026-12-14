package com.airlinemanager.homeview.contract.pact;

import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.State;
import au.com.dius.pact.provider.junitsupport.filter.InteractionFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import au.com.dius.pact.provider.spring.junit5.MockMvcTestTarget;
import com.airlinemanager.contracttesting.PactDirs;
import com.airlinemanager.homeview.application.port.in.GetGameTimeQuery;
import com.airlinemanager.homeview.application.port.in.GetHomeDashboardQuery;
import com.airlinemanager.homeview.application.port.in.GetHomeFleetQuery;
import com.airlinemanager.homeview.application.port.in.GetHomeHubsQuery;
import com.airlinemanager.homeview.application.port.in.GetHomeOperationsQuery;
import com.airlinemanager.homeview.application.port.in.GetHomeRoutesQuery;
import com.airlinemanager.homeview.application.port.in.GetHomeStandingQuery;
import com.airlinemanager.homeview.config.SecurityConfig;
import com.airlinemanager.homeview.domain.exception.HomeDashboardNotReadyException;
import com.airlinemanager.homeview.domain.model.Coordinates;
import com.airlinemanager.homeview.domain.model.GameTime;
import com.airlinemanager.homeview.domain.model.HomeDashboard;
import com.airlinemanager.homeview.domain.model.HomeFleet;
import com.airlinemanager.homeview.domain.model.HomeHub;
import com.airlinemanager.homeview.domain.model.HomeOperations;
import com.airlinemanager.homeview.domain.model.HomeRoute;
import com.airlinemanager.homeview.domain.model.HomeStanding;
import com.airlinemanager.homeview.domain.model.HubId;
import com.airlinemanager.homeview.domain.model.Iata;
import com.airlinemanager.homeview.domain.model.PlayerId;
import com.airlinemanager.homeview.domain.model.PlayerSection;
import com.airlinemanager.homeview.domain.model.ResultDayEntry;
import com.airlinemanager.homeview.domain.model.RouteId;
import com.airlinemanager.homeview.domain.model.WalletSection;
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
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;

/**
 * Provider verification of the frontend's pact {@code web-home-view-service.json} (ADR 0034, round 10 brief P10-b):
 * the real {@code HomeController}, {@code HomeResponse} mapping, {@code ApiExceptionHandler} and security in a
 * {@code @WebMvcTest}. Every state starts from the full dashboard of the pact player and takes away the one block
 * its interaction expects as null (an unstubbed query answers empty, as the real projection does before its first
 * event). Message interactions consumed by home-view are verified by the producing services.
 */
@Tag("pact-provider")
@Provider("home-view-service")
@PactFolder(PactDirs.FROM_SERVICE)
@PactFilter(value = "Synchronous/HTTP", filter = InteractionFilter.ByInteractionType.class)
@WebMvcTest(properties = {
        "app.jwt.secret=test-secret-test-secret-test-secret-123",
        "app.jwt.issuer=airline-manager-auth"
})
@Import(SecurityConfig.class)
class WebHttpPactProviderTest {

    static final String PLAYER_ID = "11111111-2222-4333-8444-555555555555";
    static final PlayerId PLAYER = new PlayerId(UUID.fromString(PLAYER_ID));
    static final String LOGGED_IN = "player " + PLAYER_ID + " is logged in";
    static final Instant T = Instant.parse("2026-12-11T04:14:51Z");
    static final LocalDate DAY = LocalDate.parse("2066-09-12");
    static final String AVATAR = "https://cdn.example.com/a/pilot1.png";

    @Autowired MockMvc mockMvc;
    @MockBean JwtDecoder jwtDecoder;
    @MockBean GetHomeDashboardQuery getDashboard;
    @MockBean GetGameTimeQuery getGameTime;
    @MockBean GetHomeRoutesQuery getRoutes;
    @MockBean GetHomeFleetQuery getFleet;
    @MockBean GetHomeHubsQuery getHubs;
    @MockBean GetHomeOperationsQuery getOperations;
    @MockBean GetHomeStandingQuery getStanding;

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

    @State(LOGGED_IN + " and has a full dashboard")
    void full() {
        dashboard(new PlayerSection("Skyward", AVATAR, 3), new WalletSection(51_003_523, 1, 2_800, 26_200_000));
        given(getGameTime.getGameTime()).willReturn(Optional.of(new GameTime(Instant.parse("2066-09-12T05:26:00.999Z"), 60)));
        given(getRoutes.getRoutes(PLAYER)).willReturn(List.of(new HomeRoute(
                new RouteId(UUID.fromString("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e11")), PLAYER, new Iata("DXB"),
                new Iata("LHR"), new Coordinates(25.2532, 55.3657), new Coordinates(51.47, -0.4543))));
        given(getHubs.getHubs(PLAYER)).willReturn(List.of(new HomeHub(
                new HubId(UUID.fromString("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e22")), PLAYER, new Iata("DXB"),
                new Coordinates(25.2528, 55.3644))));
        given(getFleet.getFleet(PLAYER)).willReturn(Optional.of(HomeFleet.restore(PLAYER, 3, 1, 2, T)));
        given(getOperations.getOperations(PLAYER)).willReturn(Optional.of(HomeOperations.restore(PLAYER, DAY,
                120_500L, 98_250L, 22_250, false, T, List.of(new ResultDayEntry(DAY, 22_250, 20_000L, T)))));
        given(getStanding.getStanding(PLAYER)).willReturn(Optional.of(HomeStanding.restore(PLAYER, 2, "REGIONAL",
                20_000, DAY, T, 3, 12, DAY, T, List.of(new HomeStanding.RankPosition(DAY, 3, T)))));
    }

    @State(LOGGED_IN + " and has no player section yet")
    void noPlayer() {
        full();
        dashboard(null, new WalletSection(51_003_523, 1, 2_800, 26_200_000));
    }

    @State(LOGGED_IN + " and has no avatar")
    void noAvatar() {
        full();
        dashboard(new PlayerSection("Skyward", null, 3), new WalletSection(51_003_523, 1, 2_800, 26_200_000));
    }

    @State(LOGGED_IN + " and has no wallet section yet")
    void noWallet() {
        full();
        dashboard(new PlayerSection("Skyward", AVATAR, 3), null);
    }

    @State(LOGGED_IN + " and sees no game time yet")
    void noGameTime() {
        full();
        given(getGameTime.getGameTime()).willReturn(Optional.empty());
    }

    @State(LOGGED_IN + " and has no fleet section yet")
    void noFleet() {
        full();
        given(getFleet.getFleet(PLAYER)).willReturn(Optional.empty());
    }

    @State(LOGGED_IN + " and has no daily result yet")
    void noOperations() {
        full();
        given(getOperations.getOperations(PLAYER)).willReturn(Optional.empty());
    }

    @State(LOGGED_IN + " and has no standing yet")
    void noStanding() {
        full();
        given(getStanding.getStanding(PLAYER)).willReturn(Optional.empty());
    }

    @State(LOGGED_IN + " and has an unpaid last day")
    void unpaidDay() {
        full();
        given(getOperations.getOperations(PLAYER)).willReturn(Optional.of(HomeOperations.restore(PLAYER, DAY,
                null, null, -4_100, true, T, List.of(new ResultDayEntry(DAY, -4_100, null, T)))));
    }

    @State(LOGGED_IN + " and is not ranked yet")
    void notRanked() {
        full();
        given(getStanding.getStanding(PLAYER)).willReturn(Optional.of(HomeStanding.restore(PLAYER, 2, "REGIONAL",
                20_000, DAY, T, null, null, null, null, List.of())));
    }

    @State(LOGGED_IN + " and has no dashboard yet")
    void notReady() {
        given(getDashboard.getDashboard(PLAYER)).willThrow(new HomeDashboardNotReadyException(PLAYER));
    }

    void dashboard(PlayerSection player, WalletSection wallet) {
        given(getDashboard.getDashboard(PLAYER)).willReturn(HomeDashboard.restore(PLAYER, player,
                player == null ? null : T, wallet, wallet == null ? null : T, T));
    }
}
