package com.airlinemanager.operations.adapter.out.messaging;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.operations.domain.event.DailyResultSettled;
import com.airlinemanager.operations.domain.event.DailyResultUnpaid;
import com.airlinemanager.operations.domain.event.DayCreditRequested;
import com.airlinemanager.operations.domain.event.DayDebitRequested;
import com.airlinemanager.operations.domain.event.FaresChanged;
import com.airlinemanager.operations.domain.event.StudyPaymentRequested;
import com.airlinemanager.operations.domain.event.StudyRefundRequested;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.outbox.OutboxMessage;
import com.airlinemanager.outbox.OutboxWriter;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Maps domain events to outbox rows in the caller's transaction: {@code FaresChanged} to
 * {@code operations.market.events.v1}, daily results to {@code operations.result.events.v1}, money
 * requests to the Wallet context's command topic in its published language. Everything is keyed by
 * player id, so one player's events and requests stay in order.
 */
@Component
class OutboxDomainEventPublisher implements DomainEventPublisher {

    static final String MARKET_AGGREGATE = "RouteMarket";
    static final String RESULT_AGGREGATE = "DailyResult";
    static final String WALLET_AGGREGATE = "Wallet";
    static final String FARES_CHANGED = "operations.FaresChanged";
    static final String DAILY_RESULT_SETTLED = "operations.DailyResultSettled";
    static final String DAILY_RESULT_UNPAID = "operations.DailyResultUnpaid";
    static final String DEBIT_REQUESTED = "wallet.DebitRequested";
    static final String CREDIT_REQUESTED = "wallet.CreditRequested";
    static final String REVENUE_REASON = "flight.revenue";
    static final String LOSS_REASON = "flight.loss";
    static final String STUDY_REASON = "route.study";
    static final String STUDY_REFUND_REASON = "study.refund";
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
            case FaresChanged e -> message(e, e.playerId(), MARKET_AGGREGATE, FARES_CHANGED,
                    OperationsTopics.MARKET_EVENTS, new FaresChangedPayloadV1(e.routeId().toString(),
                            e.playerId().toString(), e.fares().economy(), e.fares().business(), e.fares().first(),
                            e.effectiveFromGameDay().toString()));
            case DailyResultSettled e -> message(e, e.playerId(), RESULT_AGGREGATE, DAILY_RESULT_SETTLED,
                    OperationsTopics.RESULT_EVENTS, new DailyResultSettledPayloadV1(e.playerId().toString(),
                            e.gameDay().toString(), e.revenue(), e.costs(), e.profit(), e.passengers(), e.routes(),
                            e.loanCharges(), e.structuralProfit(), e.payroll()));
            case DailyResultUnpaid e -> message(e, e.playerId(), RESULT_AGGREGATE, DAILY_RESULT_UNPAID,
                    OperationsTopics.RESULT_EVENTS, new DailyResultUnpaidPayloadV1(e.playerId().toString(),
                            e.gameDay().toString(), e.amount(), e.reason(), e.profit(), e.revenue(), e.costs(),
                            e.loanCharges(), e.structuralProfit(), e.payroll()));
            case DayCreditRequested e -> walletCommand(e, e.playerId(), CREDIT_REQUESTED,
                    new MoneyRequestPayloadV1(e.requestId().toString(), e.playerId().toString(), CASH, e.amount(),
                            REVENUE_REASON));
            case DayDebitRequested e -> walletCommand(e, e.playerId(), DEBIT_REQUESTED,
                    new MoneyRequestPayloadV1(e.requestId().toString(), e.playerId().toString(), CASH, e.amount(),
                            LOSS_REASON));
            case StudyPaymentRequested e -> walletCommand(e, e.playerId(), DEBIT_REQUESTED,
                    new MoneyRequestPayloadV1(e.requestId().toString(), e.playerId().toString(), CASH, e.amount(),
                            STUDY_REASON));
            case StudyRefundRequested e -> walletCommand(e, e.playerId(), CREDIT_REQUESTED,
                    new MoneyRequestPayloadV1(e.refundRequestId().toString(), e.playerId().toString(), CASH,
                            e.amount(), STUDY_REFUND_REASON));
            default -> throw new IllegalArgumentException("No integration mapping for " + event.getClass().getName());
        };
    }

    private static OutboxMessage message(DomainEvent event, PlayerId playerId, String aggregate, String eventType,
                                         String topic, Object payload) {
        return new OutboxMessage(event.eventId(), aggregate, playerId.toString(), eventType, 1, topic, payload,
                event.occurredAt());
    }

    private static OutboxMessage walletCommand(DomainEvent event, PlayerId playerId, String eventType, Object payload) {
        return message(event, playerId, WALLET_AGGREGATE, eventType, OperationsTopics.WALLET_COMMANDS, payload);
    }
}
