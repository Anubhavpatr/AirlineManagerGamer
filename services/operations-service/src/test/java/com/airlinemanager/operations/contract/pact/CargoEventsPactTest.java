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
import com.airlinemanager.operations.application.port.in.DemandPenaltyFact;
import com.airlinemanager.operations.application.port.in.ReplicateDemandPenaltyUseCase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consumer pact operations-service ← cargo-service (round 13 brief, U-d and U-g): {@code cargo.CargoServicesChanged}
 * v1 sets the replicated passenger demand penalty; operations reads {@code playerId},
 * {@code passengerDemandPenaltyBp} and {@code changedAt}.
 */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "cargo-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class CargoEventsPactTest {

    static final String PLAYER = "55555555-6666-7777-8888-999999999999";

    final RecordingPort<ReplicateDemandPenaltyUseCase> port = RecordingPort.of(ReplicateDemandPenaltyUseCase.class,
            null);
    final Object listener = PackagePrivate.construct(
            "com.airlinemanager.operations.adapter.in.messaging.CargoEventsListener", port.port(),
            PackagePrivate.construct("com.airlinemanager.operations.adapter.in.messaging.EnvelopeReader",
                    ContractJson.bootObjectMapper()));

    @Pact(consumer = "operations-service")
    V4Pact cargoServicesChanged(MessagePactBuilder builder) {
        return EnvelopePact.event("cargo.CargoServicesChanged", 1).aggregate("CargoServices", PLAYER)
                .topic("cargo.services.events.v1")
                .payload(new PactDslJsonBody()
                        .uuid("playerId", PLAYER)
                        .integerType("passengerDemandPenaltyBp", 100L)
                        .stringMatcher("changedAt", EnvelopePact.ISO_INSTANT_REGEX, "2026-12-14T10:00:00Z"))
                .toPact(builder, "cargo.CargoServicesChanged v1");
    }

    @Test
    @PactTestFor(pactMethod = "cargoServicesChanged")
    void theDemandPenaltyIsReplicated(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        DemandPenaltyFact fact = port.only("cargoServicesChanged", DemandPenaltyFact.class);
        assertThat(fact.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
        assertThat(fact.playerId().value()).isEqualTo(UUID.fromString(PLAYER));
        assertThat(fact.penaltyBp()).isEqualTo(100);
        assertThat(fact.changedAt()).isEqualTo(Instant.parse("2026-12-14T10:00:00Z"));
    }
}
