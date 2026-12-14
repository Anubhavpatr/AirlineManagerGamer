package com.airlinemanager.player.contract.pact;

import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.State;
import au.com.dius.pact.provider.junitsupport.filter.InteractionFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import au.com.dius.pact.provider.spring.junit5.MockMvcTestTarget;
import com.airlinemanager.contracttesting.PactDirs;
import com.airlinemanager.player.application.port.in.GetPlayerProfileQuery;
import com.airlinemanager.player.application.port.in.PlayerProfile;
import com.airlinemanager.player.application.port.in.UpdatePlayerProfileUseCase;
import com.airlinemanager.player.config.SecurityConfig;
import com.airlinemanager.player.domain.exception.PlayerNotFoundException;
import com.airlinemanager.player.domain.model.AvatarUrl;
import com.airlinemanager.player.domain.model.DisplayName;
import com.airlinemanager.player.domain.model.PlayerId;
import com.airlinemanager.player.domain.model.Rank;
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

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.BDDMockito.given;

/**
 * Provider verification of the frontend's pact {@code web-player-service.json} (ADR 0034, round 10 brief P10-b): the
 * real {@code PlayerController}, {@code ApiExceptionHandler} and security in a {@code @WebMvcTest} (the value objects
 * of the request are the real ones, so the 400 codes come from the domain), the ports stubbed for the state's player.
 * Message interactions of player-service are verified by {@code PlayerMessagePactProviderTest}.
 */
@Tag("pact-provider")
@Provider("player-service")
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
    static final String AVATAR = "https://cdn.example.com/a/pilot1.png";
    static final Instant CREATED = Instant.parse("2026-12-11T04:14:51Z");

    @Autowired MockMvc mockMvc;
    @MockBean JwtDecoder jwtDecoder;
    @MockBean GetPlayerProfileQuery getProfile;
    @MockBean UpdatePlayerProfileUseCase updateProfile;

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

    @State(LOGGED_IN + " and has a profile with an avatar")
    void withAvatar() {
        given(getProfile.getProfile(PLAYER)).willReturn(profile(AVATAR));
        given(updateProfile.updateProfile(argThat(c -> c.playerId().equals(PLAYER))))
                .willAnswer(invocation -> {
                    var command = (com.airlinemanager.player.application.port.in.UpdatePlayerProfileCommand)
                            invocation.getArgument(0);
                    return new PlayerProfile(PLAYER, command.displayName(), Optional.ofNullable(command.avatarUrl()),
                            new Rank(3), CREATED);
                });
    }

    @State(LOGGED_IN + " and has a profile without an avatar")
    void withoutAvatar() {
        given(getProfile.getProfile(PLAYER)).willReturn(profile(null));
    }

    @State(LOGGED_IN + " and has no profile yet")
    void noProfile() {
        given(getProfile.getProfile(PLAYER)).willThrow(new PlayerNotFoundException(PLAYER));
    }

    static PlayerProfile profile(String avatar) {
        return new PlayerProfile(PLAYER, new DisplayName("Skyward"), Optional.ofNullable(avatar).map(AvatarUrl::new),
                new Rank(3), CREATED);
    }
}
