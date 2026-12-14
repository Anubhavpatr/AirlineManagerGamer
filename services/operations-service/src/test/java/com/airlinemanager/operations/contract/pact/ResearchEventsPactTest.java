package com.airlinemanager.operations.contract.pact;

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
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import com.airlinemanager.operations.application.port.in.ApplyStudyDiscountsUseCase;
import com.airlinemanager.operations.application.port.in.ReplicateServiceUnlocksUseCase;
import com.airlinemanager.operations.application.port.in.ServiceUnlockFact;
import com.airlinemanager.operations.application.port.in.StudyDiscountFact;
import com.airlinemanager.operations.domain.model.ServiceId;
import com.airlinemanager.operations.domain.model.ServiceSide;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consumer pact operations-service ← research-service: {@code research.ResearchCompleted} v1 with an
 * {@code AUDIT_DISCOUNT_PERCENT} or a {@code SIMULATION_DISCOUNT_PERCENT} total (round 8 study discounts, ADR 0028),
 * or a {@code SERVICE_UNLOCK} (round 11 brief S-e, ADR 0038).
 */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "research-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class ResearchEventsPactTest {

    static final String PLAYER = "11111111-2222-3333-4444-555555555555";

    final RecordingPort<ApplyStudyDiscountsUseCase> port = RecordingPort.of(ApplyStudyDiscountsUseCase.class, null);
    final RecordingPort<ReplicateServiceUnlocksUseCase> unlockPort =
            RecordingPort.of(ReplicateServiceUnlocksUseCase.class, null);
    final Object listener = PackagePrivate.construct(
            "com.airlinemanager.operations.adapter.in.messaging.ResearchEventsListener", port.port(), unlockPort.port(),
            PackagePrivate.construct("com.airlinemanager.operations.adapter.in.messaging.EnvelopeReader",
                    ContractJson.bootObjectMapper()));

    static V4Pact discount(MessagePactBuilder builder, String researchId, String kind, long total, String variant) {
        return EnvelopePact.event("research.ResearchCompleted", 1)
                .aggregate("PlayerResearch", PLAYER)
                .topic("research.research.events.v1")
                .payload(new PactDslJsonBody()
                        .uuid("playerId", PLAYER)
                        .stringType("researchId", researchId)
                        .stringMatcher("completedAt", EnvelopePact.ISO_INSTANT_REGEX, "2026-12-14T10:00:00Z")
                        .minArrayLike("effects", 1, new PactDslJsonBody()
                                .stringMatcher("kind", kind, kind)
                                .integerType("value", total), 1))
                .toPact(builder, "research.ResearchCompleted v1: " + variant);
    }

    @Pact(consumer = "operations-service")
    V4Pact auditDiscount(MessagePactBuilder builder) {
        return discount(builder, "GEN-TEAM-2", "AUDIT_DISCOUNT_PERCENT", 20, "audit discount");
    }

    @Pact(consumer = "operations-service")
    V4Pact simulationDiscount(MessagePactBuilder builder) {
        return discount(builder, "GEN-OFFICE-1", "SIMULATION_DISCOUNT_PERCENT", 15, "simulation discount");
    }

    /** Reads the player, the research id, {@code completedAt} and each effect's {@code kind} and {@code ref}. */
    @Pact(consumer = "operations-service")
    V4Pact serviceUnlock(MessagePactBuilder builder) {
        return EnvelopePact.event("research.ResearchCompleted", 1)
                .aggregate("PlayerResearch", PLAYER)
                .topic("research.research.events.v1")
                .payload(new PactDslJsonBody()
                        .uuid("playerId", PLAYER)
                        .stringType("researchId", "SRV-LOUNGES-PREMIUM")
                        .stringMatcher("completedAt", EnvelopePact.ISO_INSTANT_REGEX, "2026-12-14T10:00:00Z")
                        .minArrayLike("effects", 1, new PactDslJsonBody()
                                .stringMatcher("kind", "SERVICE_UNLOCK", "SERVICE_UNLOCK")
                                .stringMatcher("ref", "[A-Z][A-Z_]*:(PREMIUM|BUDGET)", "LOUNGES:PREMIUM"), 1))
                .toPact(builder, "research.ResearchCompleted v1: service unlock");
    }

    @Test
    @PactTestFor(pactMethod = "serviceUnlock")
    void aServiceUnlockIsReplicated(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        ServiceUnlockFact fact = unlockPort.only("researchCompleted", ServiceUnlockFact.class);
        assertThat(fact.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
        assertThat(fact.playerId().value().toString()).isEqualTo(PLAYER);
        assertThat(fact.unlocks()).singleElement().satisfies(u -> {
            assertThat(u.serviceId()).isEqualTo(ServiceId.LOUNGES);
            assertThat(u.side()).isEqualTo(ServiceSide.PREMIUM);
            assertThat(u.researchId()).isEqualTo("SRV-LOUNGES-PREMIUM");
            assertThat(u.completedAt()).isEqualTo(Instant.parse("2026-12-14T10:00:00Z"));
        });
        port.assertNoCall();
    }

    @Test
    @PactTestFor(pactMethod = "auditDiscount")
    void anAuditDiscountTotalIsApplied(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        StudyDiscountFact fact = port.only("researchCompleted", StudyDiscountFact.class);
        assertThat(fact.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
        assertThat(fact.playerId().value().toString()).isEqualTo(PLAYER);
        assertThat(fact.completedAt()).isEqualTo(Instant.parse("2026-12-14T10:00:00Z"));
        assertThat(fact.auditPercent()).isEqualTo(20L);
        assertThat(fact.simulationPercent()).isNull();
    }

    @Test
    @PactTestFor(pactMethod = "simulationDiscount")
    void aSimulationDiscountTotalIsApplied(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        StudyDiscountFact fact = port.only("researchCompleted", StudyDiscountFact.class);
        assertThat(fact.auditPercent()).isNull();
        assertThat(fact.simulationPercent()).isEqualTo(15L);
    }
}
