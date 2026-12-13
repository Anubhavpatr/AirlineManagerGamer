package com.airlinemanager.wallet.contract.pact;

import au.com.dius.pact.consumer.MessagePactBuilder;
import au.com.dius.pact.consumer.dsl.PactDslJsonBody;
import au.com.dius.pact.core.model.V4Interaction;
import au.com.dius.pact.core.model.V4Pact;
import com.airlinemanager.contracttesting.ContractJson;
import com.airlinemanager.contracttesting.EnvelopePact;
import com.airlinemanager.contracttesting.KafkaRecords;
import com.airlinemanager.contracttesting.PackagePrivate;
import com.airlinemanager.contracttesting.RecordingPort;
import com.airlinemanager.wallet.application.port.in.CreditWalletCommand;
import com.airlinemanager.wallet.application.port.in.CreditWalletUseCase;
import com.airlinemanager.wallet.application.port.in.DebitWalletCommand;
import com.airlinemanager.wallet.application.port.in.DebitWalletUseCase;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Wallet's side of the money-request commands ({@code wallet.DebitRequested} / {@code wallet.CreditRequested} v1
 * on {@code wallet.wallet.commands.v1}, ADR 0006) that every asker sends: one interaction per command, reason and
 * currency, described {@code "<command> v1: <reason> in <CURRENCY>"}. Reason and currency are exact (wallet keeps
 * the reason and its cash-flow categories depend on it), ids and amount by type.
 */
final class MoneyRequests {

    static final String PLAYER = "55555555-6666-7777-8888-999999999999";
    static final String REQUEST = "66666666-7777-8888-9999-aaaaaaaaaaaa";
    static final String DEBIT = "wallet.DebitRequested";
    static final String CREDIT = "wallet.CreditRequested";
    static final long AMOUNT = 125_000L;

    /** One expected command. */
    record Request(String command, String reason, String currency) {

        String description() {
            return command + " v1: " + reason + " in " + currency;
        }
    }

    private MoneyRequests() {
    }

    static V4Pact pact(MessagePactBuilder builder, List<Request> requests) {
        for (Request request : requests) {
            EnvelopePact.event(request.command(), 1)
                    .aggregate("Wallet", PLAYER)
                    .topic("wallet.wallet.commands.v1")
                    .payload(new PactDslJsonBody()
                            .uuid("requestId", REQUEST)
                            .uuid("playerId", PLAYER)
                            .stringValue("currency", request.currency())
                            .integerType("amount", AMOUNT)
                            .stringValue("reason", request.reason()))
                    .addTo(builder, request.description());
        }
        return builder.toPact(V4Pact.class);
    }

    /** Delivers every message to the real {@code WalletCommandsListener} and checks the command it built. */
    static void verify(List<V4Interaction.AsynchronousMessage> messages, List<Request> requests) {
        assertThat(messages).extracting(V4Interaction.AsynchronousMessage::getDescription)
                .containsExactlyInAnyOrderElementsOf(requests.stream().map(Request::description).toList());
        for (V4Interaction.AsynchronousMessage message : messages) {
            Request expected = requests.stream().filter(r -> r.description().equals(message.getDescription()))
                    .findFirst().orElseThrow();
            RecordingPort<CreditWalletUseCase> credit = RecordingPort.of(CreditWalletUseCase.class, null);
            RecordingPort<DebitWalletUseCase> debit = RecordingPort.of(DebitWalletUseCase.class, null);
            Object listener = PackagePrivate.construct(
                    "com.airlinemanager.wallet.adapter.in.messaging.WalletCommandsListener", credit.port(),
                    debit.port(), ContractJson.bootObjectMapper());

            PackagePrivate.deliver(listener, KafkaRecords.of(message));

            if (expected.command().equals(CREDIT)) {
                debit.assertNoCall();
                CreditWalletCommand c = credit.only("credit", CreditWalletCommand.class);
                assertCommand(c.eventId(), c.requestId().value(), c.playerId().value(), c.amount().currency().name(),
                        c.amount().amount(), c.reason().value(), expected);
            } else {
                credit.assertNoCall();
                DebitWalletCommand c = debit.only("debit", DebitWalletCommand.class);
                assertCommand(c.eventId(), c.requestId().value(), c.playerId().value(), c.amount().currency().name(),
                        c.amount().amount(), c.reason().value(), expected);
            }
        }
    }

    private static void assertCommand(UUID eventId, UUID requestId, UUID playerId, String currency, long amount,
                                      String reason, Request expected) {
        assertThat(eventId).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
        assertThat(requestId).isEqualTo(UUID.fromString(REQUEST));
        assertThat(playerId).isEqualTo(UUID.fromString(PLAYER));
        assertThat(currency).isEqualTo(expected.currency());
        assertThat(amount).isEqualTo(AMOUNT);
        assertThat(reason).isEqualTo(expected.reason());
    }
}
