package com.airlinemanager.progression.contract.pact;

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
import com.airlinemanager.progression.application.port.in.GrantCharacteristicPointsUseCase;
import com.airlinemanager.progression.application.port.in.ResearchGrantFact;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consumer pact progression-service ← research-service: {@code research.ResearchCompleted} v1 with a
 * {@code CHARACTERISTIC_POINTS} effect grants its value once; a research without one grants nothing.
 */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "research-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class ResearchEventsPactTest {

    static final String PLAYER = "11111111-2222-3333-4444-555555555555";

    final RecordingPort<GrantCharacteristicPointsUseCase> port = RecordingPort.of(
            GrantCharacteristicPointsUseCase.class, null);
    final Object listener = PackagePrivate.construct(
            "com.airlinemanager.progression.adapter.in.messaging.ResearchEventsListener", port.port(),
            PackagePrivate.construct("com.airlinemanager.progression.adapter.in.messaging.EnvelopeReader",
                    ContractJson.bootObjectMapper()));

    static V4Pact completed(MessagePactBuilder builder, String researchId, String kind, long value, String variant) {
        return EnvelopePact.event("research.ResearchCompleted", 1)
                .aggregate("PlayerResearch", PLAYER)
                .topic("research.research.events.v1")
                .payload(new PactDslJsonBody()
                        .uuid("playerId", PLAYER)
                        .stringType("researchId", researchId)
                        .minArrayLike("effects", 1, new PactDslJsonBody()
                                .stringMatcher("kind", kind, kind)
                                .integerType("value", value), 1))
                .toPact(builder, "research.ResearchCompleted v1: " + variant);
    }

    @Pact(consumer = "progression-service")
    V4Pact characteristicPoints(MessagePactBuilder builder) {
        return completed(builder, "GEN-BONUS-1", "CHARACTERISTIC_POINTS", 50, "characteristic points");
    }

    @Pact(consumer = "progression-service")
    V4Pact noCharacteristicPoints(MessagePactBuilder builder) {
        return completed(builder, "GEN-TEAM-1", "AUDIT_DISCOUNT_PERCENT", 10, "no characteristic points");
    }

    @Test
    @PactTestFor(pactMethod = "characteristicPoints")
    void thePointsAreGranted(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        ResearchGrantFact fact = port.only("researchCompleted", ResearchGrantFact.class);
        assertThat(fact.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
        assertThat(fact.playerId().value().toString()).isEqualTo(PLAYER);
        assertThat(fact.researchId()).isEqualTo("GEN-BONUS-1");
        assertThat(fact.points()).isEqualTo(50L);
    }

    @Test
    @PactTestFor(pactMethod = "noCharacteristicPoints")
    void anotherEffectGrantsNothing(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        port.assertNoCall();
    }
}
