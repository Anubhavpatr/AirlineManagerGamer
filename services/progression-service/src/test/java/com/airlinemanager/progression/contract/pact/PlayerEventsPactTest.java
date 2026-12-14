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
import com.airlinemanager.progression.application.port.in.PlayerNameFact;
import com.airlinemanager.progression.application.port.in.ReplicatePlayerNameUseCase;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consumer pact progression-service ← player-service: {@code player.PlayerCreated} and
 * {@code player.PlayerProfileUpdated} v1 give the display name shown in the ranking.
 */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "player-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class PlayerEventsPactTest {

    static final String PLAYER = "11111111-2222-3333-4444-555555555555";

    final RecordingPort<ReplicatePlayerNameUseCase> port = RecordingPort.of(ReplicatePlayerNameUseCase.class, null);
    final Object listener = PackagePrivate.construct(
            "com.airlinemanager.progression.adapter.in.messaging.PlayerEventsListener", port.port(),
            PackagePrivate.construct("com.airlinemanager.progression.adapter.in.messaging.EnvelopeReader",
                    ContractJson.bootObjectMapper()));

    static V4Pact player(MessagePactBuilder builder, String eventType, String name) {
        return EnvelopePact.event(eventType, 1)
                .aggregate("Player", PLAYER)
                .topic("player.player.events.v1")
                .payload(new PactDslJsonBody()
                        .uuid("playerId", PLAYER)
                        .stringType("displayName", name))
                .toPact(builder, eventType + " v1");
    }

    @Pact(consumer = "progression-service")
    V4Pact playerCreated(MessagePactBuilder builder) {
        return player(builder, "player.PlayerCreated", "skyline_ops");
    }

    @Pact(consumer = "progression-service")
    V4Pact profileUpdated(MessagePactBuilder builder) {
        return player(builder, "player.PlayerProfileUpdated", "Skyline Ops");
    }

    @Test
    @PactTestFor(pactMethod = "playerCreated")
    void theDisplayNameIsReplicated(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        PlayerNameFact fact = port.only("playerName", PlayerNameFact.class);
        assertThat(fact.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
        assertThat(fact.playerId().value().toString()).isEqualTo(PLAYER);
        assertThat(fact.displayName()).isEqualTo("skyline_ops");
    }

    @Test
    @PactTestFor(pactMethod = "profileUpdated")
    void aRenameIsReplicated(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        assertThat(port.only("playerName", PlayerNameFact.class).displayName()).isEqualTo("Skyline Ops");
    }
}
