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
import com.airlinemanager.operations.application.port.in.CharacteristicAllocatedFact;
import com.airlinemanager.operations.application.port.in.ReplicateAllocationsUseCase;
import com.airlinemanager.operations.domain.model.Characteristic;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consumer pact operations-service ← progression-service (round 9 B4): {@code progression.CharacteristicPointsAllocated}
 * v1 replicates the total allocated to one characteristic.
 */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "progression-service", providerType = ProviderType.ASYNCH,
        pactVersion = PactSpecVersion.V4)
class ProgressionEventsPactTest {

    static final String PLAYER = "55555555-6666-7777-8888-999999999999";

    final RecordingPort<ReplicateAllocationsUseCase> port = RecordingPort.of(ReplicateAllocationsUseCase.class, null);
    final Object listener = PackagePrivate.construct(
            "com.airlinemanager.operations.adapter.in.messaging.ProgressionEventsListener", port.port(),
            PackagePrivate.construct("com.airlinemanager.operations.adapter.in.messaging.EnvelopeReader",
                    ContractJson.bootObjectMapper()));

    @Pact(consumer = "operations-service")
    V4Pact allocated(MessagePactBuilder builder) {
        return EnvelopePact.event("progression.CharacteristicPointsAllocated", 1)
                .aggregate("CharacteristicPoints", PLAYER)
                .topic("progression.standing.events.v1")
                .payload(new PactDslJsonBody()
                        .uuid("playerId", PLAYER)
                        .stringMatcher("characteristic",
                                "VALUE_FOR_MONEY|COMFORT|RELIABILITY|ONBOARD_EXPERIENCE|EXTRAS", "COMFORT")
                        .integerType("total", 30)
                        .stringMatcher("allocatedAt", EnvelopePact.ISO_INSTANT_REGEX, "2026-12-14T10:00:00Z"))
                .toPact(builder, "progression.CharacteristicPointsAllocated v1");
    }

    @Test
    @PactTestFor(pactMethod = "allocated")
    void theAllocationIsReplicated(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        CharacteristicAllocatedFact fact = port.only("pointsAllocated", CharacteristicAllocatedFact.class);
        assertThat(fact.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
        assertThat(fact.playerId().value().toString()).isEqualTo(PLAYER);
        assertThat(fact.characteristic()).isEqualTo(Characteristic.COMFORT);
        assertThat(fact.total()).isEqualTo(30);
        assertThat(fact.allocatedAt()).isEqualTo(Instant.parse("2026-12-14T10:00:00Z"));
    }
}
