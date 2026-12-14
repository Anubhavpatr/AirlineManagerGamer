package com.airlinemanager.staff.adapter.out.messaging;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.outbox.OutboxMessage;
import com.airlinemanager.outbox.OutboxWriter;
import com.airlinemanager.staff.adapter.out.messaging.StaffPayloads.MoneyRequestPayloadV1;
import com.airlinemanager.staff.adapter.out.messaging.StaffPayloads.WorkforceChangedPayloadV1;
import com.airlinemanager.staff.domain.event.HiringPaymentRequested;
import com.airlinemanager.staff.domain.event.PayrollPaymentRequested;
import com.airlinemanager.staff.domain.event.StaffRefundRequested;
import com.airlinemanager.staff.domain.event.WorkforceChanged;
import com.airlinemanager.staff.domain.model.PlayerId;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Maps domain events to outbox rows in the caller's transaction: {@code staff.WorkforceChanged} to
 * {@code staff.workforce.events.v1}, money requests to the Wallet context's command topic in its published
 * language. Everything is keyed by player id, so one player's events and requests stay in order.
 */
@Component
class OutboxDomainEventPublisher implements DomainEventPublisher {

    static final String WORKFORCE_AGGREGATE = "Workforce";
    static final String WALLET_AGGREGATE = "Wallet";
    static final String WORKFORCE_CHANGED = "staff.WorkforceChanged";
    static final String DEBIT_REQUESTED = "wallet.DebitRequested";
    static final String CREDIT_REQUESTED = "wallet.CreditRequested";
    static final String HIRING_REASON = "staff.hiring";
    static final String PAYROLL_REASON = "staff.payroll";
    static final String REFUND_REASON = "staff.refund";
    static final String CASH = "CASH";

    private final OutboxWriter outboxWriter;

    OutboxDomainEventPublisher(OutboxWriter outboxWriter) {
        this.outboxWriter = outboxWriter;
    }

    @Override
    public void publish(List<? extends DomainEvent> events) {
        if (events.isEmpty()) {
            return;
        }
        outboxWriter.write(events.stream().map(OutboxDomainEventPublisher::toOutboxMessage).toList());
    }

    static OutboxMessage toOutboxMessage(DomainEvent event) {
        return switch (event) {
            case WorkforceChanged e -> new OutboxMessage(e.eventId(), WORKFORCE_AGGREGATE, e.playerId().toString(),
                    WORKFORCE_CHANGED, 1, StaffTopics.WORKFORCE_EVENTS, new WorkforceChangedPayloadV1(
                    e.playerId().toString(), e.jobs(), e.agencyWorkers(), e.permanentWorkers(), e.idleWorkers(),
                    e.dailyPayroll(), e.changedAt().toString()), e.occurredAt());
            case HiringPaymentRequested e -> walletCommand(e, e.playerId(), DEBIT_REQUESTED,
                    new MoneyRequestPayloadV1(e.requestId().toString(), e.playerId().toString(), CASH, e.amount(),
                            HIRING_REASON));
            case PayrollPaymentRequested e -> walletCommand(e, e.playerId(), DEBIT_REQUESTED,
                    new MoneyRequestPayloadV1(e.requestId().toString(), e.playerId().toString(), CASH, e.amount(),
                            PAYROLL_REASON));
            case StaffRefundRequested e -> walletCommand(e, e.playerId(), CREDIT_REQUESTED,
                    new MoneyRequestPayloadV1(e.refundRequestId().toString(), e.playerId().toString(), CASH,
                            e.amount(), REFUND_REASON));
            default -> throw new IllegalArgumentException("No integration mapping for " + event.getClass().getName());
        };
    }

    private static OutboxMessage walletCommand(DomainEvent event, PlayerId playerId, String eventType, Object payload) {
        return new OutboxMessage(event.eventId(), WALLET_AGGREGATE, playerId.toString(), eventType, 1,
                StaffTopics.WALLET_COMMANDS, payload, event.occurredAt());
    }
}
