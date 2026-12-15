package com.airlinemanager.research.contract.pact;

import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.State;
import au.com.dius.pact.provider.junitsupport.filter.InteractionFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import au.com.dius.pact.provider.spring.junit5.MockMvcTestTarget;
import com.airlinemanager.contracttesting.PactDirs;
import com.airlinemanager.research.application.port.in.GetLabQuery;
import com.airlinemanager.research.application.port.in.GetResearchQuery;
import com.airlinemanager.research.application.port.in.ItemView;
import com.airlinemanager.research.application.port.in.LabView;
import com.airlinemanager.research.application.port.in.RequestLabConversionUseCase;
import com.airlinemanager.research.application.port.in.ResearchOverview;
import com.airlinemanager.research.application.port.in.StartResearchUseCase;
import com.airlinemanager.research.config.SecurityConfig;
import com.airlinemanager.research.domain.Fixtures;
import com.airlinemanager.research.domain.exception.LabAmountOutOfRangeException;
import com.airlinemanager.research.domain.exception.LabLimitException;
import com.airlinemanager.research.domain.exception.ResearchAlreadyDoneException;
import com.airlinemanager.research.domain.exception.ResearchBusyException;
import com.airlinemanager.research.domain.exception.ResearchLockedException;
import com.airlinemanager.research.domain.exception.ResearchNotFoundException;
import com.airlinemanager.research.domain.model.ConversionId;
import com.airlinemanager.research.domain.model.ItemStatus;
import com.airlinemanager.research.domain.model.LabConversion;
import com.airlinemanager.research.domain.model.LabLimits;
import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.RequestId;
import com.airlinemanager.research.domain.model.ResearchId;
import com.airlinemanager.research.domain.model.ResearchItem;
import com.airlinemanager.research.domain.model.ResearchTotals;
import com.airlinemanager.research.domain.model.StartOutcome;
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

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;

/**
 * Provider verification of the frontend's pact {@code web-research-service.json} (ADR 0034, round 10 brief P10-b):
 * the real {@code ResearchController}, {@code ApiExceptionHandler} and security in a {@code @WebMvcTest}, the ports
 * stubbed for the state's player with items of the brief's tree ({@code Fixtures.allItems()}).
 * Message interactions of research-service are verified by {@code ResearchMessagePactProviderTest}.
 */
@Tag("pact-provider")
@Provider("research-service")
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
    static final Instant NOW = Instant.parse("2031-01-05T09:55:00Z");
    static final LocalDate DAY = LocalDate.of(2031, 1, 5);
    static final ConversionId CONVERSION = ConversionId.of("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e66");

    @Autowired MockMvc mockMvc;
    @MockBean JwtDecoder jwtDecoder;
    @MockBean GetResearchQuery getResearch;
    @MockBean StartResearchUseCase startResearch;
    @MockBean GetLabQuery getLab;
    @MockBean RequestLabConversionUseCase convert;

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

    @State(LOGGED_IN + " and is researching GEN-LAB-1")
    void researching() {
        ItemView running = new ItemView(item("GEN-LAB-1"), ItemStatus.IN_PROGRESS, Duration.ofMinutes(5), NOW,
                NOW.plusSeconds(300));
        given(getResearch.overview(PLAYER)).willReturn(new ResearchOverview(1, 300_000, running,
                new ResearchTotals(1, 10, 15, true, 50), List.of(locked())));
        given(getResearch.item(PLAYER, ResearchId.of("AIR-NS-260"))).willReturn(new ItemView(item("AIR-NS-260"),
                ItemStatus.IN_PROGRESS, Duration.ofMinutes(60), NOW, NOW.plusSeconds(3600)));
        given(getResearch.item(PLAYER, ResearchId.of("GEN-NOPE-1"))).willThrow(new ResearchNotFoundException("GEN-NOPE-1"));
    }

    @State(LOGGED_IN + " and is researching nothing")
    void idle() {
        given(getResearch.overview(PLAYER)).willReturn(new ResearchOverview(1, 300_000, null,
                new ResearchTotals(1, 10, 15, true, 50), List.of(locked())));
    }

    @State(LOGGED_IN + " and can start GEN-LAB-2")
    void canStart() {
        given(startResearch.start(PLAYER, ResearchId.of("GEN-LAB-2"))).willReturn(new StartOutcome(
                ResearchId.of("GEN-LAB-2"), RequestId.of("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9e77"), ItemStatus.PAYMENT_PENDING));
    }

    @State(LOGGED_IN + " and cannot start some researches")
    void cannotStart() {
        given(startResearch.start(PLAYER, ResearchId.of("GEN-NOPE-9"))).willThrow(new ResearchNotFoundException("GEN-NOPE-9"));
        given(startResearch.start(PLAYER, ResearchId.of("GEN-LAB-4"))).willThrow(new ResearchLockedException("GEN-LAB-4"));
        given(startResearch.start(PLAYER, ResearchId.of("GEN-LAB-1"))).willThrow(new ResearchAlreadyDoneException("GEN-LAB-1"));
        given(startResearch.start(PLAYER, ResearchId.of("GEN-BANK-1"))).willThrow(new ResearchBusyException("GEN-BANK-1"));
    }

    @State(LOGGED_IN + " and has the Lab open today")
    void labOpen() {
        given(getLab.lab(PLAYER)).willReturn(new LabView(DAY, 734, 100_000, 2_000_000, false));
        given(convert.convert(PLAYER, 500_000)).willReturn(conversion());
        given(convert.convert(PLAYER, 5)).willThrow(new LabAmountOutOfRangeException(5, 100_000, 2_000_000));
    }

    @State(LOGGED_IN + " and has converted today")
    void convertedToday() {
        given(convert.convert(PLAYER, 500_000)).willThrow(new LabLimitException(PLAYER));
    }

    @State(LOGGED_IN + " and has a pending conversion")
    void pendingConversion() {
        given(getLab.conversion(PLAYER, CONVERSION)).willReturn(conversion());
    }

    // --- round 13 (brief U-g, cargo upstream agent): the cargo track -----------------------------------------

    /** The cargo option is done: the first freighter and a cargo service can be started, the next freighter not yet. */
    @State(LOGGED_IN + " and sees the cargo track")
    void cargoTrack() {
        given(getResearch.overview(PLAYER)).willReturn(new ResearchOverview(1, 300_000, null,
                new ResearchTotals(1, 10, 15, true, 50), List.of(
                notStarted("CRG-KF-20", ItemStatus.AVAILABLE), notStarted("CRG-AF-60", ItemStatus.LOCKED),
                notStarted("CRG-SVC-COLD_CHAIN", ItemStatus.AVAILABLE))));
    }

    static ItemView notStarted(String id, ItemStatus status) {
        ResearchItem item = item(id);
        return new ItemView(item, status, item.duration(), null, null);
    }

    static ResearchItem item(String id) {
        return Fixtures.allItems().stream().filter(i -> i.id().value().equals(id)).findFirst().orElseThrow();
    }

    static ItemView locked() {
        return new ItemView(item("AIR-NS-260"), ItemStatus.LOCKED, Duration.ofMinutes(60), null, null);
    }

    static LabConversion conversion() {
        return LabConversion.request(CONVERSION, PLAYER, DAY, 500_000, 0, new LabLimits(100_000, 2_000_000), NOW);
    }
}
