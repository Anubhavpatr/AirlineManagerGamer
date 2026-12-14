package com.airlinemanager.auth.contract.pact;

import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.State;
import au.com.dius.pact.provider.junitsupport.filter.InteractionFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import au.com.dius.pact.provider.spring.junit5.MockMvcTestTarget;
import com.airlinemanager.contracttesting.PactDirs;
import com.airlinemanager.auth.application.port.in.AuthenticatedUser;
import com.airlinemanager.auth.application.port.in.LogInUseCase;
import com.airlinemanager.auth.application.port.in.RegisterUserUseCase;
import com.airlinemanager.auth.config.SecurityConfig;
import com.airlinemanager.auth.domain.model.UserId;
import com.airlinemanager.auth.domain.model.Username;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.BDDMockito.given;

/**
 * Provider verification of the frontend's pact {@code web-auth-service.json} (ADR 0034, round 10 brief P10-b): the
 * real {@code AuthController}, {@code ApiExceptionHandler} and security in a {@code @WebMvcTest}, the use cases
 * stubbed per provider state. Register and login are anonymous, so no JWT is involved.
 * Message interactions of auth-service are verified by {@code AuthMessagePactProviderTest}.
 */
@Tag("pact-provider")
@Provider("auth-service")
@PactFolder(PactDirs.FROM_SERVICE)
@PactFilter(value = "Synchronous/HTTP", filter = InteractionFilter.ByInteractionType.class)
@WebMvcTest
@Import(SecurityConfig.class)
class WebHttpPactProviderTest {

    static final UserId USER = UserId.of("6f1c2b8e-1f7a-4c3e-9b52-0a1d2e3f4a5b");
    static final String TOKEN = "eyJhbGciOiJIUzI1NiJ9.e30.c2lnbmF0dXJl";

    @Autowired MockMvc mockMvc;
    @MockBean RegisterUserUseCase registerUser;
    @MockBean LogInUseCase logIn;

    @BeforeEach
    void target(PactVerificationContext context) {
        context.setTarget(new MockMvcTestTarget(mockMvc));
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void verify(PactVerificationContext context) {
        context.verifyInteraction();
    }

    @State("username pilot1 is free")
    void usernameFree() {
        given(registerUser.register(argThat(c -> c.username().value().equals("pilot1"))))
                .willReturn(new AuthenticatedUser(USER, new Username("pilot1"), TOKEN));
    }

    @State("user pilot1 exists with password correct-horse")
    void userExists() {
        given(logIn.logIn(argThat(c -> c.username().value().equals("pilot1"))))
                .willReturn(new AuthenticatedUser(USER, new Username("pilot1"), TOKEN));
    }
}
