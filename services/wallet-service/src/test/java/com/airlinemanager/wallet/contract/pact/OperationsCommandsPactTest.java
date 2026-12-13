package com.airlinemanager.wallet.contract.pact;

import au.com.dius.pact.consumer.MessagePactBuilder;
import au.com.dius.pact.consumer.junit5.PactConsumerTest;
import au.com.dius.pact.consumer.junit5.PactTestFor;
import au.com.dius.pact.consumer.junit5.ProviderType;
import au.com.dius.pact.core.model.PactSpecVersion;
import au.com.dius.pact.core.model.V4Interaction;
import au.com.dius.pact.core.model.V4Pact;
import au.com.dius.pact.core.model.annotations.Pact;
import com.airlinemanager.wallet.contract.pact.MoneyRequests.Request;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.airlinemanager.wallet.contract.pact.MoneyRequests.CREDIT;
import static com.airlinemanager.wallet.contract.pact.MoneyRequests.DEBIT;

/** Consumer pact wallet-service ← operations-service: every money request operations-service sends (one interaction per reason). */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "operations-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class OperationsCommandsPactTest {

    static final List<Request> REQUESTS = List.of(
            new Request(CREDIT, "flight.revenue", "CASH"),
            new Request(DEBIT, "flight.loss", "CASH"),
            new Request(DEBIT, "route.study", "CASH"),
            new Request(CREDIT, "study.refund", "CASH"));

    @Pact(consumer = "wallet-service")
    V4Pact moneyRequests(MessagePactBuilder builder) {
        return MoneyRequests.pact(builder, REQUESTS);
    }

    @Test
    @PactTestFor(pactMethod = "moneyRequests")
    void everyRequestBecomesAWalletCommand(List<V4Interaction.AsynchronousMessage> messages) {
        MoneyRequests.verify(messages, REQUESTS);
    }
}
