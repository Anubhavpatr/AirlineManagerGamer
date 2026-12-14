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
import com.airlinemanager.staff.application.port.in.WorkforceView;
import com.airlinemanager.staff.config.SecurityConfig;
import com.airlinemanager.staff.domain.exception.HiringNotFoundException;
import com.airlinemanager.staff.domain.exception.HiringPendingException;
import com.airlinemanager.staff.domain.exception.InvalidWorkersException;
import com.airlinemanager.staff.domain.exception.NotEnoughAgencyWorkersException;
import com.airlinemanager.staff.domain.exception.NotEnoughIdleWorkersException;
import com.airlinemanager.staff.domain.model.HiringRequest;
import com.airlinemanager.staff.domain.model.HiringStatus;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.Wages;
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
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;

/**
 * Provider verification of the frontend's pact {@code web-staff-service.json} (ADR 0034, round 10 Part 2): the real
 * {@code StaffController}, {@code ApiExceptionHandler} and security in a {@code @WebMvcTest}, the three ports stubbed
 * for the state's player with views built as READY-staff-api.md describes ({@code new WorkforceView(...)},
 * {@code HiringRequest.restore(...)}). Message interactions are verified by {@code StaffMessagePactProviderTest}.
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
}
