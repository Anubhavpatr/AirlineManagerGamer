package com.airlinemanager.research.adapter.out.messaging;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.outbox.OutboxMessage;
import com.airlinemanager.outbox.OutboxWriter;
import com.airlinemanager.research.domain.event.BudgetCreditRequested;
import com.airlinemanager.research.domain.event.LabCreditRequested;
import com.airlinemanager.research.domain.event.LabDebitRequested;
import com.airlinemanager.research.domain.event.LabRefundRequested;
import com.airlinemanager.research.domain.event.ResearchCompleted;
import com.airlinemanager.research.domain.event.ResearchPaymentRequested;
import com.airlinemanager.research.domain.event.ResearchRefundRequested;
import com.airlinemanager.research.domain.event.ResearchStarted;
import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.RequestId;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Maps domain events to outbox rows in the caller's transaction: research events to
 * {@code research.research.events.v1}, money requests to the Wallet context's command topic in its
 * published language. Everything is keyed by player id, so one player's events and requests stay in order.
 */
@Component
class OutboxDomainEventPublisher implements DomainEventPublisher {

    static final String RESEARCH_AGGREGATE = "PlayerResearch";
    static final String WALLET_AGGREGATE = "Wallet";
    static final String RESEARCH_STARTED = "research.ResearchStarted";
    static final String RESEARCH_COMPLETED = "research.ResearchCompleted";
    static final String DEBIT_REQUESTED = "wallet.DebitRequested";
    static final String CREDIT_REQUESTED = "wallet.CreditRequested";
    static final String BUDGET_REASON = "research.budget";
    static final String PURCHASE_REASON = "research.purchase";
    static final String REFUND_REASON = "research.refund";
    static final String LAB_REASON = "lab.convert";
    static final String RESEARCH_POINTS = "RESEARCH_POINTS";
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
            case ResearchStarted e -> message(e, e.playerId(), RESEARCH_AGGREGATE, RESEARCH_STARTED,
                    ResearchTopics.RESEARCH_EVENTS, new ResearchStartedPayloadV1(e.playerId().toString(),
                            e.researchId().value(), e.startedAt().toString(), e.completesAt().toString()));
            case ResearchCompleted e -> message(e, e.playerId(), RESEARCH_AGGREGATE, RESEARCH_COMPLETED,
                    ResearchTopics.RESEARCH_EVENTS, new ResearchCompletedPayloadV1(e.playerId().toString(),
                            e.researchId().value(), e.track().name(), e.level(), e.completedAt().toString(),
                            e.effects().stream().map(f -> new ResearchCompletedPayloadV1.EffectV1(f.kind().name(),
                                    f.ref(), f.value())).toList()));
            case BudgetCreditRequested e -> money(e, e.playerId(), CREDIT_REQUESTED, e.requestId(), RESEARCH_POINTS,
                    e.amount(), BUDGET_REASON);
            case ResearchPaymentRequested e -> money(e, e.playerId(), DEBIT_REQUESTED, e.requestId(), RESEARCH_POINTS,
                    e.amount(), PURCHASE_REASON);
            case ResearchRefundRequested e -> money(e, e.playerId(), CREDIT_REQUESTED, e.refundRequestId(),
                    RESEARCH_POINTS, e.amount(), REFUND_REASON);
            case LabDebitRequested e -> money(e, e.playerId(), DEBIT_REQUESTED, e.requestId(), RESEARCH_POINTS,
                    e.rp(), LAB_REASON);
            case LabCreditRequested e -> money(e, e.playerId(), CREDIT_REQUESTED, e.requestId(), CASH, e.cash(),
                    LAB_REASON);
            case LabRefundRequested e -> money(e, e.playerId(), CREDIT_REQUESTED, e.refundRequestId(), RESEARCH_POINTS,
                    e.rp(), REFUND_REASON);
            default -> throw new IllegalArgumentException("No integration mapping for " + event.getClass().getName());
        };
    }

    private static OutboxMessage message(DomainEvent event, PlayerId playerId, String aggregate, String eventType,
                                         String topic, Object payload) {
        return new OutboxMessage(event.eventId(), aggregate, playerId.toString(), eventType, 1, topic, payload,
                event.occurredAt());
    }

    private static OutboxMessage money(DomainEvent event, PlayerId playerId, String eventType, RequestId requestId,
                                       String currency, long amount, String reason) {
        return message(event, playerId, WALLET_AGGREGATE, eventType, ResearchTopics.WALLET_COMMANDS,
                new MoneyRequestPayloadV1(requestId.toString(), playerId.toString(), currency, amount, reason));
    }
}
