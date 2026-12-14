package com.airlinemanager.homeview.contract.pact;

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
import com.airlinemanager.homeview.application.port.in.ProjectWalletUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;
import com.airlinemanager.homeview.application.port.in.WalletBalancesChangedFact;
import com.airlinemanager.homeview.application.port.in.WalletOpenedFact;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consumer pact home-view-service ← wallet-service: {@code wallet.WalletOpened}, {@code wallet.WalletCredited}
 * and {@code wallet.WalletDebited} v1 carry the balances of every currency after the event (Home wallet block).
 */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "wallet-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class WalletEventsPactTest {

    static final String CONSUMER = "home-view-service";
    static final String PLAYER = "33333333-4444-5555-6666-777777777777";

    final RecordingPort<ProjectWalletUseCase> port = RecordingPort.of(ProjectWalletUseCase.class,
            ProjectionOutcome.APPLIED);
    final Object listener = PackagePrivate.construct(
            "com.airlinemanager.homeview.adapter.in.messaging.WalletEventsListener", port.port(),
            PackagePrivate.construct("com.airlinemanager.homeview.adapter.in.messaging.EnvelopeReader",
                    ContractJson.bootObjectMapper()));

    static V4Pact balances(MessagePactBuilder builder, String eventType) {
        PactDslJsonBody payload = new PactDslJsonBody().uuid("playerId", PLAYER);
        payload.object("balances")
                .integerType("CASH", 1_500_000L)
                .integerType("CREDITS", 20L)
                .integerType("PRESTIGE", 3L)
                .integerType("RESEARCH_POINTS", 400L)
                .closeObject();
        return EnvelopePact.event(eventType, 1).aggregate("Wallet", PLAYER).topic("wallet.wallet.events.v1")
                .payload(payload).toPact(builder, eventType + " v1");
    }

    @Pact(consumer = CONSUMER)
    V4Pact walletOpened(MessagePactBuilder builder) {
        return balances(builder, "wallet.WalletOpened");
    }

    @Pact(consumer = CONSUMER)
    V4Pact walletCredited(MessagePactBuilder builder) {
        return balances(builder, "wallet.WalletCredited");
    }

    @Pact(consumer = CONSUMER)
    V4Pact walletDebited(MessagePactBuilder builder) {
        return balances(builder, "wallet.WalletDebited");
    }

    static void assertBalances(com.airlinemanager.homeview.domain.model.WalletSection balances) {
        assertThat(balances.cash()).isEqualTo(1_500_000L);
        assertThat(balances.credits()).isEqualTo(20L);
        assertThat(balances.prestige()).isEqualTo(3L);
        assertThat(balances.researchPoints()).isEqualTo(400L);
    }

    @Test
    @PactTestFor(pactMethod = "walletOpened")
    void anOpenedWalletSetsTheBalances(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        WalletOpenedFact fact = port.only("walletOpened", WalletOpenedFact.class);
        assertThat(fact.playerId().value().toString()).isEqualTo(PLAYER);
        assertBalances(fact.balances());
    }

    @Test
    @PactTestFor(pactMethod = "walletCredited")
    void aCreditReplacesTheBalances(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        assertBalances(port.only("walletBalancesChanged", WalletBalancesChangedFact.class).balances());
    }

    @Test
    @PactTestFor(pactMethod = "walletDebited")
    void aDebitReplacesTheBalances(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));

        assertBalances(port.only("walletBalancesChanged", WalletBalancesChangedFact.class).balances());
    }
}
