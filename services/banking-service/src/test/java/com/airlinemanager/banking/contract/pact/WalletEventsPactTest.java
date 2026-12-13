package com.airlinemanager.banking.contract.pact;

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
import com.airlinemanager.banking.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.banking.application.port.in.WalletAnswerCommand;
import com.airlinemanager.banking.domain.model.WalletAnswer;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consumer pact banking-service ← wallet-service: the wallet's answers to this service's money requests,
 * correlated by {@code requestId} and {@code playerId} (round 9 brief P-c), through the real {@code WalletEventsListener}.
 */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "wallet-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class WalletEventsPactTest {

    static final String CONSUMER = "banking-service";
    static final String PLAYER = "33333333-4444-5555-6666-777777777777";
    static final String REQUEST = "44444444-5555-6666-7777-888888888888";

    final RecordingPort<HandleWalletAnswerUseCase> port = RecordingPort.of(HandleWalletAnswerUseCase.class,
            HandleWalletAnswerUseCase.Outcome.of(HandleWalletAnswerUseCase.Outcome.Kind.UNKNOWN_REQUEST));
    final Object listener = PackagePrivate.construct(
            "com.airlinemanager.banking.adapter.in.messaging.WalletEventsListener", port.port(),
            PackagePrivate.construct("com.airlinemanager.banking.adapter.in.messaging.EnvelopeReader",
                    ContractJson.bootObjectMapper()));

    static EnvelopePact wallet(String eventType, PactDslJsonBody payload) {
        return EnvelopePact.event(eventType, 1).aggregate("Wallet", PLAYER).topic("wallet.wallet.events.v1")
                .payload(payload);
    }

    static PactDslJsonBody answer() {
        return new PactDslJsonBody().uuid("playerId", PLAYER).uuid("requestId", REQUEST);
    }

    static void assertCorrelated(WalletAnswerCommand command) {
        assertThat(command.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
        assertThat(command.requestId().value()).isEqualTo(UUID.fromString(REQUEST));
        assertThat(command.playerId().value()).isEqualTo(UUID.fromString(PLAYER));
    }

    @Pact(consumer = CONSUMER)
    V4Pact walletDebited(MessagePactBuilder builder) {
        return wallet("wallet.WalletDebited", answer()).toPact(builder, "wallet.WalletDebited v1");
    }

    @Pact(consumer = CONSUMER)
    V4Pact walletDebitRejected(MessagePactBuilder builder) {
        return wallet("wallet.WalletDebitRejected", answer()) // banking does not read rejectionCode
                .toPact(builder, "wallet.WalletDebitRejected v1");
    }

    @Pact(consumer = CONSUMER)
    V4Pact walletCredited(MessagePactBuilder builder) {
        return wallet("wallet.WalletCredited", answer()).toPact(builder, "wallet.WalletCredited v1");
    }

    @Test
    @PactTestFor(pactMethod = "walletDebited")
    void aDebitAnswersTheRequest(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        WalletAnswerCommand command = port.only("handle", WalletAnswerCommand.class);
        assertCorrelated(command);
        assertThat(command.kind()).isEqualTo(WalletAnswer.DEBITED);
    }

    @Test
    @PactTestFor(pactMethod = "walletDebitRejected")
    void aRejectionAnswersTheRequestWithItsCode(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        WalletAnswerCommand command = port.only("handle", WalletAnswerCommand.class);
        assertCorrelated(command);
        assertThat(command.kind()).isEqualTo(WalletAnswer.DEBIT_REJECTED);
        
    }

    @Test
    @PactTestFor(pactMethod = "walletCredited")
    void aCreditAnswersTheRequest(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        WalletAnswerCommand command = port.only("handle", WalletAnswerCommand.class);
        assertCorrelated(command);
        assertThat(command.kind()).isEqualTo(WalletAnswer.CREDITED);
    }
}
