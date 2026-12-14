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
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import com.airlinemanager.operations.application.port.in.LoanEventFact;
import com.airlinemanager.operations.application.port.in.ReplicateLoanChargesUseCase;
import com.airlinemanager.operations.domain.model.LoanCharge;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consumer pact operations-service ← banking-service (round 9 B3): the loan events that drive the daily loan charge,
 * {@code banking.LoanDisbursed}, {@code LoanTermsChanged}, {@code LoanRepaid} and {@code LoanDefaulted} v1.
 */
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "banking-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class BankingEventsPactTest {

    static final String PLAYER = "55555555-6666-7777-8888-999999999999";
    static final String LOAN = "77777777-8888-9999-aaaa-bbbbbbbbbbbb";

    final RecordingPort<ReplicateLoanChargesUseCase> port = RecordingPort.of(ReplicateLoanChargesUseCase.class,
            null);
    final Object listener = PackagePrivate.construct(
            "com.airlinemanager.operations.adapter.in.messaging.LoanEventsListener", port.port(),
            PackagePrivate.construct("com.airlinemanager.operations.adapter.in.messaging.EnvelopeReader",
                    ContractJson.bootObjectMapper()));

    static PactDslJsonBody loan() {
        return new PactDslJsonBody().uuid("loanId", LOAN).uuid("playerId", PLAYER);
    }

    static V4Pact loanEvent(MessagePactBuilder builder, String eventType, PactDslJsonBody payload) {
        return EnvelopePact.event(eventType, 1).aggregate("Loan", LOAN).topic("banking.loan.events.v1")
                .payload(payload).toPact(builder, eventType + " v1");
    }

    @Pact(consumer = "operations-service")
    V4Pact disbursed(MessagePactBuilder builder) {
        return loanEvent(builder, "banking.LoanDisbursed", loan().integerType("weeklyPayment", 12_705L));
    }

    @Pact(consumer = "operations-service")
    V4Pact termsChanged(MessagePactBuilder builder) {
        return loanEvent(builder, "banking.LoanTermsChanged", loan()
                .integerType("weeklyPayment", 7_497L)
                .stringMatcher("changedAt", EnvelopePact.ISO_INSTANT_REGEX, "2026-12-14T10:00:00Z"));
    }

    @Pact(consumer = "operations-service")
    V4Pact repaid(MessagePactBuilder builder) {
        return loanEvent(builder, "banking.LoanRepaid", loan());
    }

    @Pact(consumer = "operations-service")
    V4Pact defaulted(MessagePactBuilder builder) {
        return loanEvent(builder, "banking.LoanDefaulted", loan());
    }

    LoanEventFact deliver(V4Interaction.AsynchronousMessage message, LoanCharge.LoanEvent expected) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));
        LoanEventFact fact = port.only("loanEvent", LoanEventFact.class);
        assertThat(fact.eventId()).isEqualTo(EnvelopePact.EXAMPLE_EVENT_ID);
        assertThat(fact.event()).isEqualTo(expected);
        assertThat(fact.loanId().toString()).isEqualTo(LOAN);
        assertThat(fact.playerId().value().toString()).isEqualTo(PLAYER);
        return fact;
    }

    @Test
    @PactTestFor(pactMethod = "disbursed")
    void aDisbursedLoanStartsItsCharge(V4Interaction.AsynchronousMessage message) {
        LoanEventFact fact = deliver(message, LoanCharge.LoanEvent.DISBURSED);
        assertThat(fact.weeklyPayment()).isEqualTo(12_705L);
        assertThat(fact.at()).isEqualTo(Instant.parse(EnvelopePact.EXAMPLE_OCCURRED_AT));
    }

    @Test
    @PactTestFor(pactMethod = "termsChanged")
    void newTermsChangeTheChargeFromChangedAt(V4Interaction.AsynchronousMessage message) {
        LoanEventFact fact = deliver(message, LoanCharge.LoanEvent.TERMS_CHANGED);
        assertThat(fact.weeklyPayment()).isEqualTo(7_497L);
        assertThat(fact.at()).isEqualTo(Instant.parse("2026-12-14T10:00:00Z"));
    }

    @Test
    @PactTestFor(pactMethod = "repaid")
    void aRepaidLoanStopsItsCharge(V4Interaction.AsynchronousMessage message) {
        assertThat(deliver(message, LoanCharge.LoanEvent.REPAID).weeklyPayment()).isNull();
    }

    @Test
    @PactTestFor(pactMethod = "defaulted")
    void aDefaultedLoanIsMarked(V4Interaction.AsynchronousMessage message) {
        assertThat(deliver(message, LoanCharge.LoanEvent.DEFAULTED).weeklyPayment()).isNull();
    }
}
