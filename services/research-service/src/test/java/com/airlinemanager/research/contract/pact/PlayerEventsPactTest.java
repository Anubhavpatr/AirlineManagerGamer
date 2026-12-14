package com.airlinemanager.research.contract.pact;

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
import com.airlinemanager.research.application.port.in.OpenResearchProfileUseCase;
import com.airlinemanager.research.application.port.in.PlayerCreatedFact;

import static org.assertj.core.api.Assertions.assertThat;

/** Consumer pact research-service ← player-service: {@code player.PlayerCreated} v1 opens the research profile. */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "player-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class PlayerEventsPactTest {

    static final String PLAYER = "22222222-3333-4444-5555-666666666666";

    final RecordingPort<OpenResearchProfileUseCase> port = RecordingPort.of(OpenResearchProfileUseCase.class,
            OpenResearchProfileUseCase.Outcome.OPENED);
    final Object listener = PackagePrivate.construct(
            "com.airlinemanager.research.adapter.in.messaging.PlayerEventsListener", port.port(),
            PackagePrivate.construct("com.airlinemanager.research.adapter.in.messaging.EnvelopeReader",
                    ContractJson.bootObjectMapper()));

    @Pact(consumer = "research-service")
    V4Pact playerCreated(MessagePactBuilder builder) {
        return EnvelopePact.event("player.PlayerCreated", 1)
                .aggregate("Player", PLAYER)
                .topic("player.player.events.v1")
                .payload(new PactDslJsonBody().uuid("playerId", PLAYER))
                .toPact(builder, "player.PlayerCreated v1");
    }

    @Test
    @PactTestFor(pactMethod = "playerCreated")
    void aNewPlayerGetsAResearchProfile(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        PlayerCreatedFact fact = port.only("playerCreated", PlayerCreatedFact.class);
        assertThat(fact.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
        assertThat(fact.playerId().toString()).isEqualTo(PLAYER);
    }
}
