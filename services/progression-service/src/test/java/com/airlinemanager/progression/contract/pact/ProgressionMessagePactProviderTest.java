package com.airlinemanager.progression.contract.pact;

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
import com.airlinemanager.progression.domain.event.CharacteristicPointsAllocated;
import com.airlinemanager.progression.domain.event.RankRecorded;
import com.airlinemanager.progression.domain.event.StarsChanged;
import com.airlinemanager.progression.domain.model.Characteristic;
import com.airlinemanager.progression.domain.model.PlayerId;
import com.airlinemanager.progression.domain.model.Tier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Provider verification of progression-service's messages on {@code progression.standing.events.v1} (round 9 brief
 * P-c, ADR 0030): for each interaction a consumer pact names, the real domain event, mapped by the real
 * {@code OutboxDomainEventPublisher} and enveloped as the outbox relay does ({@link WireEnvelopes}).
 */
@Tag("pact-provider")
@Provider("progression-service")
@PactFolder(PactDirs.FROM_SERVICE)
@PactFilter(value = "Asynchronous/Messages", filter = InteractionFilter.ByInteractionType.class)
class ProgressionMessagePactProviderTest {

    static final WireEnvelopes WIRE = WireEnvelopes.of("progression-service",
            "com.airlinemanager.progression.adapter.out.messaging.OutboxDomainEventPublisher");
    static final Instant AT = Instant.parse("2026-12-14T10:00:00.123456Z");
    static final PlayerId PLAYER = PlayerId.of("55555555-6666-7777-8888-999999999999");
    static final LocalDate DAY = LocalDate.of(2026, 12, 13);

    @BeforeEach
    void target(PactVerificationContext context) {
        context.setTarget(new MessageTestTarget());
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void verify(PactVerificationContext context) {
        context.verifyInteraction();
    }

    static UUID id() {
        return UUID.randomUUID();
    }

    // operations-service: characteristic allocations

    @PactVerifyProvider("progression.CharacteristicPointsAllocated v1")
    MessageAndMetadata allocated() {
        return WIRE.message(new CharacteristicPointsAllocated(id(), AT, PLAYER, Characteristic.COMFORT, 10, 30, 20,
                AT));
    }

    // home-view-service: the standing block

    @PactVerifyProvider("progression.StarsChanged v1")
    MessageAndMetadata starsChanged() {
        return WIRE.message(new StarsChanged(id(), AT, PLAYER, DAY, 2, 1, Tier.REGIONAL, 20_000));
    }

    @PactVerifyProvider("progression.StarsChanged v1: previousStars null")
    MessageAndMetadata firstStars() {
        return WIRE.message(new StarsChanged(id(), AT, PLAYER, DAY, 1, null, Tier.REGIONAL, 5_000));
    }

    @PactVerifyProvider("progression.RankRecorded v1")
    MessageAndMetadata rankRecorded() {
        return WIRE.message(new RankRecorded(id(), AT, PLAYER, DAY, 2, 3, 12, 20_000, 2, Tier.REGIONAL));
    }

    @PactVerifyProvider("progression.RankRecorded v1: previousPosition null")
    MessageAndMetadata firstRank() {
        return WIRE.message(new RankRecorded(id(), AT, PLAYER, DAY, 3, null, 12, 5_000, 1, Tier.REGIONAL));
    }
}
