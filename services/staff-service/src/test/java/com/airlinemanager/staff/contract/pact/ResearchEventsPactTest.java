package com.airlinemanager.staff.contract.pact;

import au.com.dius.pact.consumer.MessagePactBuilder;
import au.com.dius.pact.consumer.dsl.PactDslJsonBody;
import au.com.dius.pact.consumer.junit5.PactConsumerTest;
import au.com.dius.pact.consumer.junit5.PactTestFor;
import au.com.dius.pact.consumer.junit5.ProviderType;
import au.com.dius.pact.core.model.PactSpecVersion;
import au.com.dius.pact.core.model.V4Interaction;
import au.com.dius.pact.core.model.V4Pact;
import au.com.dius.pact.core.model.annotations.Pact;
import com.airlinemanager.contracttesting.ContractJson;
import com.airlinemanager.contracttesting.EnvelopePact;
import com.airlinemanager.contracttesting.KafkaRecords;
import com.airlinemanager.contracttesting.PackagePrivate;
import com.airlinemanager.contracttesting.RecordingPort;
import com.airlinemanager.staff.application.port.in.ApplyResearchPerksUseCase;
import com.airlinemanager.staff.application.port.in.RecordResearchPerksUseCase;
import com.airlinemanager.staff.application.port.in.ResearchPerksFact;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.ResearchPerks;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consumer pact staff-service ← research-service (round 13 brief, U-e and U-g): the staff perk effects of
 * {@code research.ResearchCompleted} v1. Staff reads {@code playerId}, {@code completedAt} and each effect's
 * {@code kind} and {@code value} (the player's new total); {@code researchId} only for the log.
 */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "research-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class ResearchEventsPactTest {

    static final String PLAYER = "11111111-2222-3333-4444-555555555555";
    static final String KINDS = "HIRING_DISCOUNT_PERCENT|TRAINING_DISCOUNT_PERCENT|MANAGER_COVER_BONUS";

    final RecordingPort<RecordResearchPerksUseCase> record = RecordingPort.of(RecordResearchPerksUseCase.class, null);
    final RecordingPort<ApplyResearchPerksUseCase> apply = RecordingPort.of(ApplyResearchPerksUseCase.class, null);
    final Object listener = PackagePrivate.construct(
            "com.airlinemanager.staff.adapter.in.messaging.ResearchEventsListener", record.port(), apply.port(),
            PackagePrivate.construct("com.airlinemanager.staff.adapter.in.messaging.EnvelopeReader",
                    ContractJson.bootObjectMapper()));

    @Pact(consumer = "staff-service")
    V4Pact staffPerks(MessagePactBuilder builder) {
        return EnvelopePact.event("research.ResearchCompleted", 1).aggregate("PlayerResearch", PLAYER)
                .topic("research.research.events.v1")
                .payload(new PactDslJsonBody()
                        .uuid("playerId", PLAYER)
                        .stringType("researchId", "GEN-STAFF-1")
                        .stringMatcher("completedAt", EnvelopePact.ISO_INSTANT_REGEX, "2026-12-14T10:00:00Z")
                        .minArrayLike("effects", 1, new PactDslJsonBody()
                                .stringMatcher("kind", KINDS, "HIRING_DISCOUNT_PERCENT")
                                .integerType("value", 20L), 1))
                .toPact(builder, "research.ResearchCompleted v1: staff perks");
    }

    @Test
    @PactTestFor(pactMethod = "staffPerks")
    void thePerkIsRecordedThenTheWorkforceRecomputed(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        ResearchPerksFact fact = record.only("researchCompleted", ResearchPerksFact.class);
        assertThat(fact.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
        assertThat(fact.playerId().value()).isEqualTo(UUID.fromString(PLAYER));
        assertThat(fact.perks()).isEqualTo(new ResearchPerks(20, 0, 0));
        assertThat(fact.completedAt()).isEqualTo(Instant.parse("2026-12-14T10:00:00Z"));
        assertThat(apply.only("recompute", PlayerId.class)).isEqualTo(fact.playerId());
    }
}
