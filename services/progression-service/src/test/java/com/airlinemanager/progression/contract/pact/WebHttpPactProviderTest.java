package com.airlinemanager.progression.contract.pact;

import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.State;
import au.com.dius.pact.provider.junitsupport.filter.InteractionFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import au.com.dius.pact.provider.spring.junit5.MockMvcTestTarget;
import com.airlinemanager.contracttesting.PactDirs;
import com.airlinemanager.progression.application.port.in.AllocateCharacteristicPointsUseCase;
import com.airlinemanager.progression.application.port.in.CharacteristicPointsView;
import com.airlinemanager.progression.application.port.in.GetCharacteristicPointsQuery;
import com.airlinemanager.progression.application.port.in.GetRankingQuery;
import com.airlinemanager.progression.application.port.in.GetStandingQuery;
import com.airlinemanager.progression.application.port.in.RankingView;
import com.airlinemanager.progression.application.port.in.StandingView;
import com.airlinemanager.progression.config.SecurityConfig;
import com.airlinemanager.progression.domain.exception.CharacteristicCapException;
import com.airlinemanager.progression.domain.exception.InvalidCharacteristicException;
import com.airlinemanager.progression.domain.exception.InvalidPageException;
import com.airlinemanager.progression.domain.exception.InvalidPointsException;
import com.airlinemanager.progression.domain.exception.InvalidTierException;
import com.airlinemanager.progression.domain.exception.PointsUnavailableException;
import com.airlinemanager.progression.domain.model.Characteristic;
import com.airlinemanager.progression.domain.model.PlayerId;
import com.airlinemanager.progression.domain.model.SevenDays;
import com.airlinemanager.progression.domain.model.StarRules;
import com.airlinemanager.progression.domain.model.Tier;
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

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;

/**
 * Provider verification of the frontend's pact {@code web-progression-service.json} (ADR 0034, round 10 brief
 * P10-b): the real {@code ProgressionController}, {@code ApiExceptionHandler} and security in a {@code @WebMvcTest},
 * the ports stubbed per provider state for the state's player only, so a request whose JWT {@code sub} is not that
 * player would get no data. The JWT decoder is mocked: the consumer's example bearer token decodes to the player.
 * Message interactions of progression-service are verified by {@code ProgressionMessagePactProviderTest}.
 */
@Tag("pact-provider")
@Provider("progression-service")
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
    static final PlayerId OTHER = PlayerId.of("99999999-8888-4777-8666-555555555555");
    static final String LOGGED_IN = "player " + PLAYER_ID + " is logged in";
    static final LocalDate DAY = LocalDate.parse("2026-12-13");

    @Autowired MockMvc mockMvc;
    @MockBean JwtDecoder jwtDecoder;
    @MockBean GetStandingQuery standing;
    @MockBean GetRankingQuery ranking;
    @MockBean GetCharacteristicPointsQuery points;
    @MockBean AllocateCharacteristicPointsUseCase allocate;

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

    @State(LOGGED_IN)
    void loggedIn() {
        given(ranking.ranking(eq(PLAYER), eq("UNKNOWN"), eq(0))).willThrow(new InvalidTierException("unknown tier"));
        given(ranking.ranking(eq(PLAYER), isNull(), eq(-1))).willThrow(new InvalidPageException("page < 0"));
    }

    @State(LOGGED_IN + " and has a standing")
    void hasStanding() {
        given(standing.standing(PLAYER)).willReturn(new StandingView(3, Tier.REGIONAL, 180_000, DAY,
                sevenDays(), new StarRules.NextStar(4, 250_000)));
    }

    @State(LOGGED_IN + " and has no daily result yet")
    void noResultYet() {
        given(standing.standing(PLAYER)).willReturn(new StandingView(0, Tier.NONE, 0, null, List.of(),
                new StarRules.NextStar(1, 10_000)));
    }

    @State(LOGGED_IN + " and has ten stars")
    void tenStars() {
        given(standing.standing(PLAYER)).willReturn(new StandingView(10, Tier.GLOBAL, 9_000_000, DAY, sevenDays(),
                null));
    }

    @State(LOGGED_IN + " and is ranked")
    void ranked() {
        given(ranking.ranking(PLAYER, null, 0)).willReturn(new RankingView(DAY, 2, 0, GetRankingQuery.PAGE_SIZE,
                List.of(line(1, OTHER), line(2, PLAYER)), line(2, PLAYER)));
    }

    @State(LOGGED_IN + " and is not ranked")
    void notRanked() {
        given(ranking.ranking(PLAYER, "REGIONAL", 0)).willReturn(new RankingView(DAY, 1, 0, GetRankingQuery.PAGE_SIZE,
                List.of(line(1, OTHER)), null));
    }

    @State(LOGGED_IN + " and sees no ranking snapshot yet")
    void noSnapshot() {
        given(ranking.ranking(PLAYER, null, 0)).willReturn(new RankingView(null, 0, 0, GetRankingQuery.PAGE_SIZE,
                List.of(), null));
    }

    @State(LOGGED_IN + " and has characteristic points")
    void hasPoints() {
        given(points.characteristicPoints(PLAYER)).willReturn(pointsView());
    }

    @State(LOGGED_IN + " and has too few unallocated points")
    void tooFewPoints() {
        willThrow(new PointsUnavailableException("only 20 unallocated")).given(allocate)
                .allocate(eq(PLAYER), eq("COMFORT"), anyInt());
    }

    @State(LOGGED_IN + " and would pass the cap of COMFORT")
    void passesCap() {
        willThrow(new CharacteristicCapException("cap 300")).given(allocate)
                .allocate(eq(PLAYER), eq("COMFORT"), anyInt());
    }

    @State(LOGGED_IN + " and allocates points off the step")
    void offStep() {
        willThrow(new InvalidPointsException("steps of 10")).given(allocate)
                .allocate(eq(PLAYER), eq("COMFORT"), anyInt());
    }

    @State(LOGGED_IN + " and allocates to SAFETY")
    void toSafety() {
        willThrow(new InvalidCharacteristicException("SAFETY takes no points")).given(allocate)
                .allocate(eq(PLAYER), eq("SAFETY"), anyInt());
    }

    static List<SevenDays.DayEntry> sevenDays() {
        return List.of(new SevenDays.DayEntry(DAY.minusDays(1), -5_000, true), new SevenDays.DayEntry(DAY, 125_000, true));
    }

    static RankingView.Line line(int position, PlayerId player) {
        return new RankingView.Line(position, player, "Skyward", 180_000, 3, Tier.REGIONAL);
    }

    static CharacteristicPointsView pointsView() {
        return new CharacteristicPointsView(20, Map.of(Characteristic.VALUE_FOR_MONEY, 0, Characteristic.COMFORT, 30,
                Characteristic.RELIABILITY, 0, Characteristic.ONBOARD_EXPERIENCE, 0, Characteristic.EXTRAS, 0), 300, 10);
    }
}
