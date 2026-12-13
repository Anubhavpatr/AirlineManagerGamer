package com.airlinemanager.banking.adapter.out.messaging;

import com.airlinemanager.banking.adapter.out.messaging.LoanPayloads.LoanDefaultedPayloadV1;
import com.airlinemanager.banking.adapter.out.messaging.LoanPayloads.LoanDisbursedPayloadV1;
import com.airlinemanager.banking.adapter.out.messaging.LoanPayloads.LoanInstallmentMissedPayloadV1;
import com.airlinemanager.banking.adapter.out.messaging.LoanPayloads.LoanInstallmentPaidPayloadV1;
import com.airlinemanager.banking.adapter.out.messaging.LoanPayloads.LoanRepaidPayloadV1;
import com.airlinemanager.banking.adapter.out.messaging.LoanPayloads.LoanTermsChangedPayloadV1;
import com.airlinemanager.banking.domain.event.DisbursementRequested;
import com.airlinemanager.banking.domain.event.InstallmentRequested;
import com.airlinemanager.banking.domain.event.LoanDefaulted;
import com.airlinemanager.banking.domain.event.LoanDisbursed;
import com.airlinemanager.banking.domain.event.LoanInstallmentMissed;
import com.airlinemanager.banking.domain.event.LoanInstallmentPaid;
import com.airlinemanager.banking.domain.event.LoanRepaid;
import com.airlinemanager.banking.domain.event.LoanTermsChanged;
import com.airlinemanager.banking.domain.event.RefundRequested;
import com.airlinemanager.banking.domain.event.RepaymentRequested;
import com.airlinemanager.banking.domain.model.PlayerId;
import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.outbox.OutboxMessage;
import com.airlinemanager.outbox.OutboxWriter;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Maps domain events to outbox rows in the caller's transaction: loan events to
 * {@code banking.loan.events.v1}, money requests to the Wallet context's command topic in its published
 * language. Everything is keyed by player id, so one player's loan events and requests stay in order.
 */
@Component
class OutboxDomainEventPublisher implements DomainEventPublisher {

    static final String LOAN_AGGREGATE = "Loan";
    static final String WALLET_AGGREGATE = "Wallet";
    static final String LOAN_DISBURSED = "banking.LoanDisbursed";
    static final String LOAN_INSTALLMENT_PAID = "banking.LoanInstallmentPaid";
    static final String LOAN_INSTALLMENT_MISSED = "banking.LoanInstallmentMissed";
    static final String LOAN_REPAID = "banking.LoanRepaid";
    static final String LOAN_DEFAULTED = "banking.LoanDefaulted";
    static final String LOAN_TERMS_CHANGED = "banking.LoanTermsChanged";
    static final String DEBIT_REQUESTED = "wallet.DebitRequested";
    static final String CREDIT_REQUESTED = "wallet.CreditRequested";
    static final String DISBURSEMENT_REASON = "loan.disbursement";
    static final String INSTALLMENT_REASON = "loan.installment";
    static final String REPAYMENT_REASON = "loan.repayment";
    static final String REFUND_REASON = "loan.refund";
    static final String CASH = "CASH";

    private final OutboxWriter outboxWriter;

    OutboxDomainEventPublisher(OutboxWriter outboxWriter) {
        this.outboxWriter = outboxWriter;
    }

    @Override
    public void publish(List<? extends DomainEvent> events) {
        outboxWriter.write(events.stream().map(OutboxDomainEventPublisher::toOutboxMessage).toList());
    }

    static OutboxMessage toOutboxMessage(DomainEvent event) {
        return switch (event) {
            case LoanDisbursed e -> loanEvent(e, e.playerId(), LOAN_DISBURSED, new LoanDisbursedPayloadV1(
                    e.loanId().toString(), e.playerId().toString(), e.bankId().code(), e.principal(), e.annualRateBp(),
                    e.charges(), e.total(), e.weeklyPayment(), e.termWeeks()));
            case LoanInstallmentPaid e -> loanEvent(e, e.playerId(), LOAN_INSTALLMENT_PAID,
                    new LoanInstallmentPaidPayloadV1(e.loanId().toString(), e.playerId().toString(), e.installment(),
                            e.amount(), e.remaining()));
            case LoanInstallmentMissed e -> loanEvent(e, e.playerId(), LOAN_INSTALLMENT_MISSED,
                    new LoanInstallmentMissedPayloadV1(e.loanId().toString(), e.playerId().toString(),
                            e.installment(), e.amount(), e.penalty(), e.consecutiveMisses()));
            case LoanRepaid e -> loanEvent(e, e.playerId(), LOAN_REPAID,
                    new LoanRepaidPayloadV1(e.loanId().toString(), e.playerId().toString()));
            case LoanDefaulted e -> loanEvent(e, e.playerId(), LOAN_DEFAULTED,
                    new LoanDefaultedPayloadV1(e.loanId().toString(), e.playerId().toString(), e.remaining()));
            case LoanTermsChanged e -> loanEvent(e, e.playerId(), LOAN_TERMS_CHANGED,
                    new LoanTermsChangedPayloadV1(e.loanId().toString(), e.playerId().toString(), e.weeklyPayment(),
                            e.weeksLeft(), e.remaining(), e.reason().name(), e.changedAt().toString()));
            case DisbursementRequested e -> walletCommand(e, e.playerId(), CREDIT_REQUESTED,
                    new MoneyRequestPayloadV1(e.requestId().toString(), e.playerId().toString(), CASH, e.amount(),
                            DISBURSEMENT_REASON));
            case InstallmentRequested e -> walletCommand(e, e.playerId(), DEBIT_REQUESTED,
                    new MoneyRequestPayloadV1(e.requestId().toString(), e.playerId().toString(), CASH, e.amount(),
                            INSTALLMENT_REASON));
            case RepaymentRequested e -> walletCommand(e, e.playerId(), DEBIT_REQUESTED,
                    new MoneyRequestPayloadV1(e.requestId().toString(), e.playerId().toString(), CASH, e.amount(),
                            REPAYMENT_REASON));
            case RefundRequested e -> walletCommand(e, e.playerId(), CREDIT_REQUESTED,
                    new MoneyRequestPayloadV1(e.refundRequestId().toString(), e.playerId().toString(), CASH,
                            e.amount(), REFUND_REASON));
            default -> throw new IllegalArgumentException("No integration mapping for " + event.getClass().getName());
        };
    }

    private static OutboxMessage loanEvent(DomainEvent event, PlayerId playerId, String eventType, Object payload) {
        return new OutboxMessage(event.eventId(), LOAN_AGGREGATE, playerId.toString(), eventType, 1,
                BankingTopics.LOAN_EVENTS, payload, event.occurredAt());
    }

    private static OutboxMessage walletCommand(DomainEvent event, PlayerId playerId, String eventType, Object payload) {
        return new OutboxMessage(event.eventId(), WALLET_AGGREGATE, playerId.toString(), eventType, 1,
                BankingTopics.WALLET_COMMANDS, payload, event.occurredAt());
    }
}
