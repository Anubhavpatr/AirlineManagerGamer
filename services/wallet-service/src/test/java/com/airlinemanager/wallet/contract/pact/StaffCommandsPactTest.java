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

/** Consumer pact wallet-service ← staff-service (round 10 brief, B4): hiring, payroll and their refund, in CASH;
 * round 12 (ADR 0041) adds {@code staff.training}. */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "staff-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class StaffCommandsPactTest {

    static final List<Request> REQUESTS = List.of(
            new Request(DEBIT, "staff.hiring", "CASH"),
            new Request(DEBIT, "staff.payroll", "CASH"),
            new Request(DEBIT, "staff.training", "CASH"),
            new Request(CREDIT, "staff.refund", "CASH"));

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
