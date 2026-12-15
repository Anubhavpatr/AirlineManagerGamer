package com.airlinemanager.cargo.adapter.out.messaging;

import com.airlinemanager.cargo.application.port.out.DomainEventPublisher;
import com.airlinemanager.cargo.domain.event.CargoLossRequested;
import com.airlinemanager.cargo.domain.event.CargoRevenueRequested;
import com.airlinemanager.cargo.domain.event.CargoServicesChanged;
import com.airlinemanager.cargo.domain.model.PlayerId;
import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.outbox.OutboxMessage;
import com.airlinemanager.outbox.OutboxWriter;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/**
 * Maps domain events to outbox rows in the caller's transaction: {@code cargo.CargoServicesChanged} to
 * {@code cargo.services.events.v1}, a cargo day's money request to the Wallet context's command topic in its published
 * language. Everything is keyed by player id, so one player's events and requests stay in order.
 */
@Component
class OutboxDomainEventPublisher implements DomainEventPublisher {

    static final String SERVICES_AGGREGATE = "CargoServices";
    static final String WALLET_AGGREGATE = "Wallet";
    static final String SERVICES_CHANGED = "cargo.CargoServicesChanged";
    static final String CREDIT_REQUESTED = "wallet.CreditRequested";
    static final String DEBIT_REQUESTED = "wallet.DebitRequested";
    static final String REVENUE_REASON = "cargo.revenue";
    static final String LOSS_REASON = "cargo.loss";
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
            case CargoServicesChanged e -> new OutboxMessage(e.eventId(), SERVICES_AGGREGATE, e.playerId().toString(),
                    SERVICES_CHANGED, 1, CargoTopics.SERVICES_EVENTS, new CargoServicesChangedPayloadV1(
                    e.playerId().toString(), e.passengerDemandPenaltyBp(), e.changedAt().toString()), e.occurredAt());
            case CargoRevenueRequested e -> walletCommand(e, e.playerId(), CREDIT_REQUESTED, e.requestId(),
                    e.amount(), REVENUE_REASON);
            case CargoLossRequested e -> walletCommand(e, e.playerId(), DEBIT_REQUESTED, e.requestId(), e.amount(),
                    LOSS_REASON);
            default -> throw new IllegalArgumentException("No integration mapping for " + event.getClass().getName());
        };
    }

    private static OutboxMessage walletCommand(DomainEvent event, PlayerId playerId, String eventType, UUID requestId,
                                               long amount, String reason) {
        return new OutboxMessage(event.eventId(), WALLET_AGGREGATE, playerId.toString(), eventType, 1,
                CargoTopics.WALLET_COMMANDS, new MoneyRequestPayloadV1(requestId.toString(), playerId.toString(),
                CASH, amount, reason), event.occurredAt());
    }
}
