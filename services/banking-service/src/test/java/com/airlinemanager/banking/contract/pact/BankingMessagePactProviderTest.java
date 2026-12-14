package com.airlinemanager.banking.contract.pact;

import au.com.dius.pact.provider.MessageAndMetadata;
import au.com.dius.pact.provider.PactVerifyProvider;
import au.com.dius.pact.provider.junit5.MessageTestTarget;
import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.filter.InteractionFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFilter;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import com.airlinemanager.contracttesting.PactDirs;
import com.airlinemanager.contracttesting.WireEnvelopes;
import com.airlinemanager.banking.domain.event.*;
import com.airlinemanager.banking.domain.model.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;

import java.time.Instant;
import java.util.UUID;

/**
 * Provider verification of banking-service's messages (round 9 brief P-c): for each interaction a consumer pact
 * names, the real domain event, mapped by the real {@code OutboxDomainEventPublisher} and enveloped as the outbox
 * relay does ({@link WireEnvelopes}).
 */
@Tag("pact-provider")
@Provider("banking-service")
@PactFolder(PactDirs.FROM_SERVICE)
@PactFilter(value = "Asynchronous/Messages", filter = InteractionFilter.ByInteractionType.class)
class BankingMessagePactProviderTest {

    static final WireEnvelopes WIRE = WireEnvelopes.of("banking-service",
            "com.airlinemanager.banking.adapter.out.messaging.OutboxDomainEventPublisher");
    static final Instant AT = Instant.parse("2026-12-14T10:00:00.123456Z");
    static final String PLAYER_ID = "55555555-6666-7777-8888-999999999999";
    static final String REQUEST_ID = "66666666-7777-8888-9999-aaaaaaaaaaaa";
    static final PlayerId PLAYER = PlayerId.of(PLAYER_ID);
    static final RequestId REQUEST = RequestId.of(REQUEST_ID);
    static final LoanId LOAN = LoanId.of("77777777-8888-9999-aaaa-bbbbbbbbbbbb");

    @BeforeEach
    void target(PactVerificationContext context) {
        context.setTarget(new MessageTestTarget());
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void verify(PactVerificationContext context) {
        context.verifyInteraction();
    }

    static UUID id() {
        return UUID.randomUUID();
    }

    // wallet-service: money requests (one interaction per reason)

    @PactVerifyProvider("wallet.CreditRequested v1: loan.disbursement in CASH")
    MessageAndMetadata disbursement() {
        return WIRE.message(new DisbursementRequested(id(), AT, LOAN, PLAYER, REQUEST, 125_000));
    }

    @PactVerifyProvider("wallet.DebitRequested v1: loan.installment in CASH")
    MessageAndMetadata installment() {
        return WIRE.message(new InstallmentRequested(id(), AT, LOAN, PLAYER, REQUEST, 1, 125_000));
    }

    @PactVerifyProvider("wallet.DebitRequested v1: loan.repayment in CASH")
    MessageAndMetadata repayment() {
        return WIRE.message(new RepaymentRequested(id(), AT, LOAN, PLAYER, REQUEST, 125_000));
    }

    @PactVerifyProvider("wallet.CreditRequested v1: loan.refund in CASH")
    MessageAndMetadata refund() {
        return WIRE.message(new RefundRequested(id(), AT, LOAN, PLAYER, REQUEST,
                RequestId.of("88888888-9999-aaaa-bbbb-cccccccccccc"), 125_000));
    }

    // operations-service: the loan events behind the daily loan charge (round 9 B3)

    @PactVerifyProvider("banking.LoanDisbursed v1")
    MessageAndMetadata loanDisbursed() {
        return WIRE.message(new LoanDisbursed(id(), AT, LOAN, PLAYER, new BankId("HARBOUR"), 125_000, 900, 2_500,
                152_460, 12_705, 12));
    }

    @PactVerifyProvider("banking.LoanTermsChanged v1")
    MessageAndMetadata loanTermsChanged() {
        return WIRE.message(new LoanTermsChanged(id(), AT, LOAN, PLAYER, 7_497, 9, 67_473,
                LoanTermsChangeReason.SHORTEN, AT));
    }

    @PactVerifyProvider("banking.LoanRepaid v1")
    MessageAndMetadata loanRepaid() {
        return WIRE.message(new LoanRepaid(id(), AT, LOAN, PLAYER));
    }

    @PactVerifyProvider("banking.LoanDefaulted v1")
    MessageAndMetadata loanDefaulted() {
        return WIRE.message(new LoanDefaulted(id(), AT, LOAN, PLAYER, 60_000));
    }
}
