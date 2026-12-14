package com.airlinemanager.auth.contract.pact;

import au.com.dius.pact.provider.MessageAndMetadata;
import au.com.dius.pact.provider.PactVerifyProvider;
import au.com.dius.pact.provider.junit5.MessageTestTarget;
import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.filter.InteractionFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import com.airlinemanager.auth.domain.event.UserRegistered;
import com.airlinemanager.auth.domain.model.EmailAddress;
import com.airlinemanager.auth.domain.model.UserId;
import com.airlinemanager.auth.domain.model.Username;
import com.airlinemanager.contracttesting.PactDirs;
import com.airlinemanager.contracttesting.WireEnvelopes;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;

import java.time.Instant;
import java.util.UUID;

/** Provider verification of auth-service's messages (round 9 brief P-c), from the real domain event. */
@Tag("pact-provider")
@Provider("auth-service")
@PactFolder(PactDirs.FROM_SERVICE)
@PactFilter(value = "Asynchronous/Messages", filter = InteractionFilter.ByInteractionType.class)
class AuthMessagePactProviderTest {

    static final WireEnvelopes WIRE = WireEnvelopes.of("auth-service",
            "com.airlinemanager.auth.adapter.out.messaging.OutboxDomainEventPublisher");

    @BeforeEach
    void target(PactVerificationContext context) {
        context.setTarget(new MessageTestTarget());
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void verify(PactVerificationContext context) {
        context.verifyInteraction();
    }

    @PactVerifyProvider("identity.UserRegistered v1")
    MessageAndMetadata userRegistered() {
        return WIRE.message(new UserRegistered(UUID.randomUUID(), Instant.parse("2026-12-14T10:00:00.123456Z"),
                UserId.of("22222222-3333-4444-5555-666666666666"), new Username("skyline_ops"),
                new EmailAddress("ops@example.test")));
    }
}
