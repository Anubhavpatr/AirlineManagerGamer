package com.airlinemanager.cargo.contract.pact;

import au.com.dius.pact.consumer.MessagePactBuilder;
import au.com.dius.pact.consumer.dsl.PactDslJsonBody;
import au.com.dius.pact.consumer.junit5.PactConsumerTest;
import au.com.dius.pact.consumer.junit5.PactTestFor;
import au.com.dius.pact.consumer.junit5.ProviderType;
import au.com.dius.pact.core.model.PactSpecVersion;
import au.com.dius.pact.core.model.V4Interaction;
import au.com.dius.pact.core.model.V4Pact;
import au.com.dius.pact.core.model.annotations.Pact;
import com.airlinemanager.cargo.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.cargo.application.port.in.WalletAnswerCommand;
import com.airlinemanager.cargo.domain.model.WalletAnswer;
import com.airlinemanager.contracttesting.ContractJson;
import com.airlinemanager.contracttesting.EnvelopePact;
import com.airlinemanager.contracttesting.KafkaRecords;
import com.airlinemanager.contracttesting.PackagePrivate;
import com.airlinemanager.contracttesting.RecordingPort;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consumer pact cargo-service ← wallet-service (round 13 brief C-f): the wallet's answers to the cargo days' requests,
 * correlated by {@code requestId} and {@code playerId}.
 */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "wallet-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class WalletEventsPactTest {

    static final String CONSUMER = "cargo-service";
    static final String PLAYER = "33333333-4444-5555-6666-777777777777";
    static final String REQUEST = "44444444-5555-6666-7777-888888888888";

    final RecordingPort<HandleWalletAnswerUseCase> port = RecordingPort.of(HandleWalletAnswerUseCase.class, null);
    final Object listener = PackagePrivate.construct(
            "com.airlinemanager.cargo.adapter.in.messaging.WalletEventsListener", port.port(),
            PackagePrivate.construct("com.airlinemanager.cargo.adapter.in.messaging.EnvelopeReader",
                    ContractJson.bootObjectMapper()));

    static V4Pact wallet(MessagePactBuilder builder, String eventType) {
        return EnvelopePact.event(eventType, 1).aggregate("Wallet", PLAYER).topic("wallet.wallet.events.v1")
                .payload(new PactDslJsonBody().uuid("playerId", PLAYER).uuid("requestId", REQUEST))
                .toPact(builder, eventType + " v1");
    }

    private WalletAnswer delivered(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));
        WalletAnswerCommand command = port.only("handle", WalletAnswerCommand.class);
        assertThat(command.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
        assertThat(command.requestId()).hasToString(REQUEST);
        assertThat(command.playerId()).hasToString(PLAYER);
        return command.kind();
    }

    @Pact(consumer = CONSUMER)
    V4Pact walletCredited(MessagePactBuilder builder) {
        return wallet(builder, "wallet.WalletCredited");
    }

    @Pact(consumer = CONSUMER)
    V4Pact walletDebited(MessagePactBuilder builder) {
        return wallet(builder, "wallet.WalletDebited");
    }

    @Pact(consumer = CONSUMER)
    V4Pact walletDebitRejected(MessagePactBuilder builder) {
        return wallet(builder, "wallet.WalletDebitRejected");
    }

    @Test
    @PactTestFor(pactMethod = "walletCredited")
    void aCreditAnswersTheRequest(V4Interaction.AsynchronousMessage message) {
        assertThat(delivered(message)).isEqualTo(WalletAnswer.CREDITED);
    }

    @Test
    @PactTestFor(pactMethod = "walletDebited")
    void aDebitAnswersTheRequest(V4Interaction.AsynchronousMessage message) {
        assertThat(delivered(message)).isEqualTo(WalletAnswer.DEBITED);
    }

    @Test
    @PactTestFor(pactMethod = "walletDebitRejected")
    void aRejectionAnswersTheRequest(V4Interaction.AsynchronousMessage message) {
        assertThat(delivered(message)).isEqualTo(WalletAnswer.DEBIT_REJECTED);
    }
}
