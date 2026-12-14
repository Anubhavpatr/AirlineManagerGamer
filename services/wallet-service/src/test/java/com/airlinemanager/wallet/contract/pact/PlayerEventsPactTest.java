package com.airlinemanager.wallet.contract.pact;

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
import com.airlinemanager.wallet.application.port.in.OpenWalletForPlayerCommand;
import com.airlinemanager.wallet.application.port.in.OpenWalletForPlayerUseCase;

import static org.assertj.core.api.Assertions.assertThat;

/** Consumer pact wallet-service ← player-service: {@code player.PlayerCreated} v1 opens the wallet. */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "player-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class PlayerEventsPactTest {

    static final String PLAYER = "22222222-3333-4444-5555-666666666666";

    final RecordingPort<OpenWalletForPlayerUseCase> port = RecordingPort.of(OpenWalletForPlayerUseCase.class,
            OpenWalletForPlayerUseCase.Outcome.OPENED);
    final Object listener = PackagePrivate.construct(
            "com.airlinemanager.wallet.adapter.in.messaging.PlayerCreatedListener", port.port(),
            ContractJson.bootObjectMapper());

    @Pact(consumer = "wallet-service")
    V4Pact playerCreated(MessagePactBuilder builder) {
        return EnvelopePact.event("player.PlayerCreated", 1)
                .aggregate("Player", PLAYER)
                .topic("player.player.events.v1")
                .payload(new PactDslJsonBody().uuid("playerId", PLAYER))
                .toPact(builder, "player.PlayerCreated v1");
    }

    @Test
    @PactTestFor(pactMethod = "playerCreated")
    void aNewPlayerGetsAWallet(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        OpenWalletForPlayerCommand command = port.only("openWallet", OpenWalletForPlayerCommand.class);
        assertThat(command.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
        assertThat(command.playerId().toString()).isEqualTo(PLAYER);
    }
}
