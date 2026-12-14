package com.airlinemanager.player.contract.pact;

import au.com.dius.pact.provider.MessageAndMetadata;
import au.com.dius.pact.provider.PactVerifyProvider;
import au.com.dius.pact.provider.junit5.MessageTestTarget;
import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.filter.InteractionFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import com.airlinemanager.contracttesting.PactDirs;
import com.airlinemanager.contracttesting.WireEnvelopes;
import com.airlinemanager.player.domain.event.PlayerCreated;
import com.airlinemanager.player.domain.event.PlayerProfileUpdated;
import com.airlinemanager.player.domain.model.AvatarUrl;
import com.airlinemanager.player.domain.model.DisplayName;
import com.airlinemanager.player.domain.model.PlayerId;
import com.airlinemanager.player.domain.model.Rank;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;

import java.time.Instant;
import java.util.UUID;

/**
 * Provider verification of player-service's messages (round 9 brief P-c) for wallet, research and home-view:
 * real domain events, real outbox mapping, the relay's envelope.
 */
@Tag("pact-provider")
@Provider("player-service")
@PactFolder(PactDirs.FROM_SERVICE)
@PactFilter(value = "Asynchronous/Messages", filter = InteractionFilter.ByInteractionType.class)
class PlayerMessagePactProviderTest {

    static final WireEnvelopes WIRE = WireEnvelopes.of("player-service",
            "com.airlinemanager.player.adapter.out.messaging.OutboxDomainEventPublisher");
    static final PlayerId PLAYER = PlayerId.of("22222222-3333-4444-5555-666666666666");
    static final Instant AT = Instant.parse("2026-12-14T10:00:00.123456Z");
    static final AvatarUrl AVATAR = new AvatarUrl("https://cdn.example.test/avatars/skyline.png");

    @BeforeEach
    void target(PactVerificationContext context) {
        context.setTarget(new MessageTestTarget());
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void verify(PactVerificationContext context) {
        context.verifyInteraction();
    }

    @PactVerifyProvider("player.PlayerCreated v1")
    MessageAndMetadata playerCreated() {
        return WIRE.message(new PlayerCreated(UUID.randomUUID(), AT, PLAYER, new DisplayName("skyline_ops"), AVATAR,
                Rank.INITIAL));
    }

    @PactVerifyProvider("player.PlayerCreated v1: avatarUrl null")
    MessageAndMetadata playerCreatedWithoutAvatar() {
        return WIRE.message(new PlayerCreated(UUID.randomUUID(), AT, PLAYER, new DisplayName("skyline_ops"), null,
                Rank.INITIAL));
    }

    @PactVerifyProvider("player.PlayerProfileUpdated v1")
    MessageAndMetadata profileUpdated() {
        return WIRE.message(new PlayerProfileUpdated(UUID.randomUUID(), AT, PLAYER, new DisplayName("Skyline Ops"),
                AVATAR));
    }

    @PactVerifyProvider("player.PlayerProfileUpdated v1: avatarUrl null")
    MessageAndMetadata profileUpdatedWithoutAvatar() {
        return WIRE.message(new PlayerProfileUpdated(UUID.randomUUID(), AT, PLAYER, new DisplayName("Skyline Ops"),
                null));
    }
}
