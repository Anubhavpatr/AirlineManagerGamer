package com.airlinemanager.banking.adapter.out.messaging;

import com.airlinemanager.banking.adapter.out.messaging.LoanPayloads.LoanDisbursedPayloadV1;
import com.airlinemanager.banking.domain.event.DisbursementRequested;
import com.airlinemanager.banking.domain.event.InstallmentRequested;
import com.airlinemanager.banking.domain.event.LoanDisbursed;
import com.airlinemanager.banking.domain.event.RefundRequested;
import com.airlinemanager.banking.domain.event.RepaymentRequested;
import com.airlinemanager.banking.domain.model.BankId;
import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.banking.domain.model.PlayerId;
import com.airlinemanager.banking.domain.model.RequestId;
import com.airlinemanager.outbox.OutboxMessage;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class OutboxDomainEventPublisherTest {

    static final LoanId LOAN = LoanId.newId();
    static final PlayerId PLAYER = PlayerId.of("77777777-7777-7777-7777-777777777777");
    static final Instant AT = Instant.parse("2026-12-11T10:00:00Z");
    static final RequestId REQUEST = new RequestId(UUID.randomUUID());

    @Test
    void loanEventsGoToTheLoanTopicKeyedByPlayer() {
        OutboxMessage m = OutboxDomainEventPublisher.toOutboxMessage(new LoanDisbursed(UUID.randomUUID(), AT, LOAN,
                PLAYER, new BankId("MINIBANK"), 100_000, 1080, 1661, 101_661, 12_708, 8));
        assertThat(m.topic()).isEqualTo("banking.loan.events.v1");
        assertThat(m.eventType()).isEqualTo("banking.LoanDisbursed");
        assertThat(m.aggregateId()).isEqualTo(PLAYER.toString());
        assertThat(m.payload()).isEqualTo(new LoanDisbursedPayloadV1(LOAN.toString(), PLAYER.toString(), "MINIBANK",
                100_000, 1080, 1661, 101_661, 12_708, 8));
    }

    @Test
    void moneyRequestsUseTheWalletLanguageAndLoanReasons() {
        OutboxMessage credit = OutboxDomainEventPublisher.toOutboxMessage(
                new DisbursementRequested(UUID.randomUUID(), AT, LOAN, PLAYER, REQUEST, 100_000));
        assertThat(credit.topic()).isEqualTo("wallet.wallet.commands.v1");
        assertThat(credit.eventType()).isEqualTo("wallet.CreditRequested");
        assertThat(credit.payload()).isEqualTo(new MoneyRequestPayloadV1(REQUEST.toString(), PLAYER.toString(), "CASH",
                100_000, "loan.disbursement"));
        assertThat(((MoneyRequestPayloadV1) OutboxDomainEventPublisher.toOutboxMessage(new InstallmentRequested(
                UUID.randomUUID(), AT, LOAN, PLAYER, REQUEST, 1, 12_708)).payload()).reason())
                .isEqualTo("loan.installment");
        OutboxMessage repayment = OutboxDomainEventPublisher.toOutboxMessage(
                new RepaymentRequested(UUID.randomUUID(), AT, LOAN, PLAYER, REQUEST, 5_000));
        assertThat(repayment.eventType()).isEqualTo("wallet.DebitRequested");
        assertThat(((MoneyRequestPayloadV1) repayment.payload()).reason()).isEqualTo("loan.repayment");
        RequestId refund = new RequestId(UUID.randomUUID());
        OutboxMessage refunded = OutboxDomainEventPublisher.toOutboxMessage(
                new RefundRequested(UUID.randomUUID(), AT, LOAN, PLAYER, refund, REQUEST, 5_000));
        assertThat(refunded.eventType()).isEqualTo("wallet.CreditRequested");
        assertThat(refunded.payload()).isEqualTo(new MoneyRequestPayloadV1(refund.toString(), PLAYER.toString(),
                "CASH", 5_000, "loan.refund"));
    }

    @Test
    void loanTermsChangedGoesToTheLoanTopicWithReasonAndChangedAt() {
        OutboxMessage m = OutboxDomainEventPublisher.toOutboxMessage(new com.airlinemanager.banking.domain.event
                .LoanTermsChanged(UUID.randomUUID(), AT, LOAN, PLAYER, 7_500, 8, 60_000,
                com.airlinemanager.banking.domain.model.LoanTermsChangeReason.REPAYMENT, AT));
        assertThat(m.topic()).isEqualTo("banking.loan.events.v1");
        assertThat(m.eventType()).isEqualTo("banking.LoanTermsChanged");
        assertThat(m.eventVersion()).isEqualTo(1);
        assertThat(m.aggregateId()).isEqualTo(PLAYER.toString());
        assertThat(m.payload()).isEqualTo(new LoanPayloads.LoanTermsChangedPayloadV1(LOAN.toString(),
                PLAYER.toString(), 7_500, 8, 60_000, "REPAYMENT", "2026-12-11T10:00:00Z"));
    }
}
