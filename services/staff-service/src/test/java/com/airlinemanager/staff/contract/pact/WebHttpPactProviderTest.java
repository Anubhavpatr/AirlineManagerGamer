package com.airlinemanager.staff.contract.pact;

import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.State;
import au.com.dius.pact.provider.junitsupport.filter.InteractionFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import au.com.dius.pact.provider.spring.junit5.MockMvcTestTarget;
import com.airlinemanager.contracttesting.PactDirs;
import com.airlinemanager.staff.application.port.in.GetWorkforceQuery;
import com.airlinemanager.staff.application.port.in.HireStaffUseCase;
import com.airlinemanager.staff.application.port.in.RetireStaffUseCase;
import com.airlinemanager.staff.application.port.in.TrainStaffUseCase;
import com.airlinemanager.staff.application.port.in.WorkforceView;
import com.airlinemanager.staff.config.SecurityConfig;
import com.airlinemanager.staff.domain.exception.HiringNotFoundException;
import com.airlinemanager.staff.domain.exception.HiringPendingException;
import com.airlinemanager.staff.domain.exception.InvalidWorkersException;
import com.airlinemanager.staff.domain.exception.NotEnoughAgencyWorkersException;
import com.airlinemanager.staff.domain.exception.NotEnoughIdleWorkersException;
import com.airlinemanager.staff.domain.exception.TrainingNotFoundException;
import com.airlinemanager.staff.domain.model.HiringRequest;
import com.airlinemanager.staff.domain.model.HiringStatus;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.ResearchPerks;
import com.airlinemanager.staff.domain.model.StaffLevels;
import com.airlinemanager.staff.domain.model.TrainingArea;
import com.airlinemanager.staff.domain.model.TrainingCosts;
import com.airlinemanager.staff.domain.model.TrainingRequest;
import com.airlinemanager.staff.domain.model.TrainingStatus;
import com.airlinemanager.staff.domain.model.TrainingStep;
import com.airlinemanager.staff.domain.model.Wages;
import com.airlinemanager.staff.domain.model.Workforce;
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
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;

/**
 * Provider verification of the frontend's pact {@code web-staff-service.json} (ADR 0034, round 10 Part 2): the real
 * {@code StaffController}, {@code ApiExceptionHandler} and security in a {@code @WebMvcTest}, the three ports stubbed
 * for the state's player with views built as READY-staff-api.md describes ({@code new WorkforceView(...)},
 * {@code HiringRequest.restore(...)}). Message interactions are verified by {@code StaffMessagePactProviderTest}.
 *
 * <p>Round 12 part 1 (brief T-h): the training states build a real {@link Workforce} and answer
 * {@code POST /api/staff/training} with the real domain ({@code requestTraining}, request id {@link #REQUEST}), so
 * every body gets the answer the service would give (the three 400 codes, 409 not enough trainable workers, 409
 * training pending); {@code GET /api/staff/training/{id}} answers the state's training under the asked id, or 404
 * {@code staff.training_not_found} where the state has none.
 */
@Tag("pact-provider")
@Provider("staff-service")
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
    static final UUID REQUEST = UUID.fromString("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9ecc");
    static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");

    @Autowired MockMvc mockMvc;
    @MockBean JwtDecoder jwtDecoder;
    @MockBean GetWorkforceQuery query;
    @MockBean HireStaffUseCase hire;
    @MockBean RetireStaffUseCase retire;
    @MockBean TrainStaffUseCase train;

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

    @State(LOGGED_IN + " and has staff for its hub, route and aircraft")
    void staffed() {
        given(query.workforce(PLAYER)).willReturn(view(Optional.empty()));
        given(hire.hire(PLAYER, 10)).willReturn(hiring(HiringStatus.PAYMENT_PENDING));
        given(hire.hire(PLAYER, 0)).willThrow(new InvalidWorkersException("at least one worker"));
        given(hire.hire(PLAYER, 500)).willThrow(new NotEnoughAgencyWorkersException("only 27 agency workers"));
        given(query.hiring(PLAYER, REQUEST)).willReturn(hiring(HiringStatus.HIRED));
        UUID other = UUID.fromString("0193b2a4-7c1e-7d55-9f0e-2a0d6c3b9edd");
        given(query.hiring(PLAYER, other)).willThrow(new HiringNotFoundException("no such hiring"));
        given(retire.retire(PLAYER, 2)).willReturn(view(Optional.empty()));
        given(retire.retire(PLAYER, 0)).willThrow(new InvalidWorkersException("at least one worker"));
        given(retire.retire(PLAYER, 3)).willThrow(new NotEnoughIdleWorkersException("no idle workers"));
    }

    @State(LOGGED_IN + " and has a hiring waiting for the wallet")
    void hiringPending() {
        given(query.workforce(PLAYER)).willReturn(view(Optional.of(hiring(HiringStatus.PAYMENT_PENDING))));
        given(hire.hire(PLAYER, 5)).willThrow(new HiringPendingException("a hiring waits for the wallet"));
    }

    static HiringRequest hiring(HiringStatus status) {
        return HiringRequest.restore(REQUEST, 10, 3_000, NOW, status,
                status == HiringStatus.PAYMENT_PENDING ? null : NOW, status == HiringStatus.HIRED ? 10 : 0, null, 0);
    }

    static WorkforceView view(Optional<HiringRequest> pending) {
        return new WorkforceView(37, 27, 10, 0, 27 * 120 + 10 * 60, Wages.defaults(), 25, 6, 6, pending);
    }

    // --- round 12 part 1 (brief T-h, training agent): training and managers ---------------------------------

    static final Wages WAGES = Wages.defaults();
    static final TrainingCosts COSTS = TrainingCosts.defaults();

    /** 37 jobs (25 hub, 6 route, 6 aircraft), 27 agency workers and 10 untrained recruits. */
    static Workforce untrained(List<TrainingRequest> trainings) {
        return workforce(StaffLevels.recruitsOnly(10), trainings);
    }

    /**
     * 37 jobs and 125 permanent workers (88 idle): 4 recruits, GROUND 40 entry and 80 professionals, CABIN 0 entry
     * and 0 professionals, 1 manager (covering 40 of 124: over the ratio); GROUND gauges 120, 80 and 40 units.
     */
    static Workforce trainedWithAManager(List<TrainingRequest> trainings) {
        return workforce(new StaffLevels(4, Map.of(TrainingArea.GROUND, 40), Map.of(TrainingArea.GROUND, 80), 1),
                trainings);
    }

    static Workforce workforce(StaffLevels levels, List<TrainingRequest> trainings) {
        int agency = Math.max(0, 37 - levels.permanent());
        return Workforce.restore(PLAYER, 25, 6, 6, levels, WAGES, WAGES.dailyPayroll(agency, levels), List.of(),
                trainings);
    }

    static TrainingRequest training(UUID id, TrainingStatus status) {
        return TrainingRequest.restore(id, TrainingArea.GROUND, TrainingStep.ENTRY, 10, 4_000, NOW, status,
                status == TrainingStatus.PAYMENT_PENDING ? null : NOW, status == TrainingStatus.TRAINED ? 10 : 0,
                null, 0);
    }

    /** GET staff from {@code state}; POST training through the real domain on a fresh copy; GET training as given. */
    void stubTraining(Supplier<Workforce> state, TrainingStatus known) {
        given(query.workforce(PLAYER)).willAnswer(invocation -> WorkforceView.of(state.get(), WAGES, COSTS));
        given(train.train(eq(PLAYER), any(), any(), any())).willAnswer(invocation -> state.get().requestTraining(
                invocation.getArgument(1), invocation.getArgument(2), invocation.getArgument(3), REQUEST, COSTS, NOW));
        if (known == null) {
            given(query.training(eq(PLAYER), any(UUID.class))).willAnswer(invocation -> {
                throw new TrainingNotFoundException("No training " + invocation.getArgument(1));
            });
        } else {
            given(query.training(eq(PLAYER), any(UUID.class)))
                    .willAnswer(invocation -> training(invocation.getArgument(1), known));
        }
    }

    @State(LOGGED_IN + " and has untrained staff")
    void untrainedStaff() {
        stubTraining(() -> untrained(List.of()), null);
    }

    @State(LOGGED_IN + " and has a training being paid")
    void trainingBeingPaid() {
        stubTraining(() -> untrained(List.of(training(REQUEST, TrainingStatus.PAYMENT_PENDING))),
                TrainingStatus.PAYMENT_PENDING);
    }

    @State(LOGGED_IN + " and has trained staff and a manager")
    void trainedStaffAndAManager() {
        stubTraining(() -> trainedWithAManager(List.of(training(REQUEST, TrainingStatus.TRAINED))),
                TrainingStatus.TRAINED);
    }

    @State(LOGGED_IN + " and has a rejected training")
    void rejectedTraining() {
        stubTraining(() -> untrained(List.of(training(REQUEST, TrainingStatus.REJECTED))), TrainingStatus.REJECTED);
    }

    @State(LOGGED_IN + " and has a timed-out training")
    void timedOutTraining() {
        stubTraining(() -> untrained(List.of(training(REQUEST, TrainingStatus.TIMED_OUT))), TrainingStatus.TIMED_OUT);
    }

    // --- round 13 (brief U-e and U-g, cargo upstream agent): research perks ---------------------------------

    /** 37 jobs; 7 GROUND entry, 2 professionals and 1 manager (covering 9), with the three perks researched. */
    @State(LOGGED_IN + " and has staff research perks")
    void staffResearchPerks() {
        ResearchPerks perks = new ResearchPerks(20, 25, 10);
        Wages wages = perks.applyTo(WAGES);
        StaffLevels levels = new StaffLevels(0, Map.of(TrainingArea.GROUND, 7), Map.of(TrainingArea.GROUND, 2), 1);
        Workforce staff = Workforce.restore(PLAYER, 25, 6, 6, levels, wages, wages.dailyPayroll(27, levels), List.of(),
                List.of());
        given(query.workforce(PLAYER)).willReturn(WorkforceView.of(staff, wages, perks.applyTo(COSTS), perks));
    }
}
