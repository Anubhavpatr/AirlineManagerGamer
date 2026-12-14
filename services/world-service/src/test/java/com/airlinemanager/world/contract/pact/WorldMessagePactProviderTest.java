package com.airlinemanager.world.contract.pact;

import au.com.dius.pact.provider.MessageAndMetadata;
import au.com.dius.pact.provider.PactVerifyProvider;
import au.com.dius.pact.provider.junit5.MessageTestTarget;
import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.loader.PactFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import au.com.dius.pact.provider.junitsupport.filter.InteractionFilter;
import com.airlinemanager.contracttesting.PactDirs;
import com.airlinemanager.contracttesting.WireEnvelopes;
import com.airlinemanager.world.domain.event.GameWorldStarted;
import com.airlinemanager.world.domain.model.GameSpeed;
import com.airlinemanager.world.domain.model.GameWorldId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;

import java.time.Instant;
import java.util.UUID;

/**
 * Provider verification of world-service's messages (round 9 brief P-c): {@code world.GameWorldStarted} v1 for
 * fleet, operations, banking, research and home-view. Only message interactions ({@code @PactFilter}); the HTTP
 * interactions of the same files are verified by {@code WorldHttpPactProviderTest}.
 */
@Tag("pact-provider")
@Provider("world-service")
@PactFolder(PactDirs.FROM_SERVICE)
@PactFilter(value = "Asynchronous/Messages", filter = InteractionFilter.ByInteractionType.class)
class WorldMessagePactProviderTest {

    static final WireEnvelopes WIRE = WireEnvelopes.of("world-service",
            "com.airlinemanager.world.adapter.out.messaging.OutboxDomainEventPublisher");

    @BeforeEach
    void target(PactVerificationContext context) {
        context.setTarget(new MessageTestTarget());
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void verify(PactVerificationContext context) {
        context.verifyInteraction();
    }

    @PactVerifyProvider("world.GameWorldStarted v1")
    MessageAndMetadata gameWorldStarted() {
        return WIRE.message(new GameWorldStarted(UUID.randomUUID(), Instant.parse("2026-12-14T09:00:00.123456Z"),
                GameWorldId.MAIN, Instant.parse("2026-01-01T00:00:00Z"), Instant.parse("2026-12-14T09:00:00.123456Z"),
                new GameSpeed(60)));
    }
}
