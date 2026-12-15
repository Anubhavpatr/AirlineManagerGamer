package com.airlinemanager.fleet.adapter.out.messaging;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.fleet.domain.event.AircraftAssigned;
import com.airlinemanager.fleet.domain.event.AircraftDelivered;
import com.airlinemanager.fleet.domain.event.AircraftDeliveryScheduled;
import com.airlinemanager.fleet.domain.event.AircraftOrderCancelled;
import com.airlinemanager.fleet.domain.event.AircraftOrderPaymentRequested;
import com.airlinemanager.fleet.domain.event.AircraftOrderRefundRequested;
import com.airlinemanager.fleet.domain.event.AircraftOrdered;
import com.airlinemanager.fleet.domain.event.AircraftPaymentRequested;
import com.airlinemanager.fleet.domain.event.AircraftRefundRequested;
import com.airlinemanager.fleet.domain.event.AircraftSaleCreditRequested;
import com.airlinemanager.fleet.domain.event.AircraftSold;
import com.airlinemanager.fleet.domain.event.AircraftUnassigned;
import com.airlinemanager.fleet.domain.event.CabinConfigured;
import com.airlinemanager.fleet.domain.event.MaintenanceCheckCompleted;
import com.airlinemanager.fleet.domain.event.MaintenanceCheckRejected;
import com.airlinemanager.fleet.domain.event.MaintenanceCheckRequested;
import com.airlinemanager.fleet.domain.model.Money;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.RequestPurpose;
import com.airlinemanager.outbox.OutboxMessage;
import com.airlinemanager.outbox.OutboxWriter;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Maps Aircraft domain events to outbox rows in the caller's transaction (ADR 0011). Fleet events go
 * to {@code fleet.aircraft.events.v1}; payment and refund requests go to the Wallet context's command
 * topic in its own published language. Everything is keyed by player id. {@link CabinConfigured} and
 * {@link MaintenanceCheckRejected} stay internal in 6a: no other context needs them.
 */
@Component
class OutboxDomainEventPublisher implements DomainEventPublisher {

    static final String AIRCRAFT_AGGREGATE = "Aircraft";
    static final String WALLET_AGGREGATE = "Wallet";
    static final String AIRCRAFT_ORDERED = "fleet.AircraftOrdered";
    static final String AIRCRAFT_DELIVERED = "fleet.AircraftDelivered";
    static final String AIRCRAFT_DELIVERY_SCHEDULED = "fleet.AircraftDeliveryScheduled";
    static final String AIRCRAFT_SOLD = "fleet.AircraftSold";
    static final String AIRCRAFT_ORDER_CANCELLED = "fleet.AircraftOrderCancelled";
    static final String AIRCRAFT_ASSIGNED = "fleet.AircraftAssigned";
    static final String AIRCRAFT_UNASSIGNED = "fleet.AircraftUnassigned";
    static final String MAINTENANCE_CHECK_COMPLETED = "fleet.MaintenanceCheckCompleted";
    static final String DEBIT_REQUESTED = "wallet.DebitRequested";
    static final String CREDIT_REQUESTED = "wallet.CreditRequested";

    private final OutboxWriter outboxWriter;

    OutboxDomainEventPublisher(OutboxWriter outboxWriter) {
        this.outboxWriter = outboxWriter;
    }

    @Override
    public void publish(List<? extends DomainEvent> events) {
        List<OutboxMessage> messages = events.stream().map(OutboxDomainEventPublisher::toOutboxMessage)
                .flatMap(Optional::stream).toList();
        if (!messages.isEmpty()) {
            outboxWriter.write(messages);
        }
    }

    /** The integration message of a domain event, or empty for an internal one. */
    static Optional<OutboxMessage> toOutboxMessage(DomainEvent event) {
        Objects.requireNonNull(event, "event");
        return switch (event) {
            case AircraftOrdered e -> fleetEvent(e, e.playerId(), AIRCRAFT_ORDERED,
                    new AircraftOrderedPayloadV1(e.aircraftId().toString(), e.playerId().toString(),
                            e.modelId().code(), e.price().amount(), e.requestId().toString()));
            case AircraftDelivered e -> fleetEvent(e, e.playerId(), AIRCRAFT_DELIVERED,
                    new AircraftDeliveredPayloadV1(e.aircraftId().toString(), e.playerId().toString(),
                            e.modelId().code(), e.modelName(), e.registration().value(), e.cabin().economy(),
                            e.cabin().business(), e.cabin().first()));
            case AircraftDeliveryScheduled e -> fleetEvent(e, e.playerId(), AIRCRAFT_DELIVERY_SCHEDULED,
                    new AircraftDeliveryScheduledPayloadV1(e.aircraftId().toString(), e.playerId().toString(),
                            e.modelId().code(), e.registration().value(), e.deliveryDueAt().toString()));
            case AircraftSold e -> fleetEvent(e, e.playerId(), AIRCRAFT_SOLD,
                    new AircraftSoldPayloadV1(e.aircraftId().toString(), e.playerId().toString(),
                            e.modelId().code(), e.registration().value(), e.value().amount(),
                            e.requestId().toString()));
            case AircraftSaleCreditRequested e -> walletCommand(e, e.playerId(), CREDIT_REQUESTED,
                    moneyRequest(e.requestId().toString(), e.playerId(), e.amount(),
                            RequestPurpose.SALE.walletReason()));
            case AircraftOrderCancelled e -> fleetEvent(e, e.playerId(), AIRCRAFT_ORDER_CANCELLED,
                    new AircraftOrderCancelledPayloadV1(e.aircraftId().toString(), e.playerId().toString(),
                            e.reason().code()));
            case AircraftAssigned e -> fleetEvent(e, e.playerId(), AIRCRAFT_ASSIGNED,
                    new AircraftAssignedPayloadV1(e.aircraftId().toString(), e.playerId().toString(),
                            e.routeId().toString(), e.weeklyRotations(), e.departures(), e.cabin().economy(),
                            e.cabin().business(), e.cabin().first(), e.cruiseKmh(), e.roundTripMinutes(),
                            e.distanceKm(), e.cargoTonnes()));
            case AircraftUnassigned e -> fleetEvent(e, e.playerId(), AIRCRAFT_UNASSIGNED,
                    new AircraftUnassignedPayloadV1(e.aircraftId().toString(), e.playerId().toString(),
                            e.routeId().toString(), e.reason().code()));
            case MaintenanceCheckCompleted e -> fleetEvent(e, e.playerId(), MAINTENANCE_CHECK_COMPLETED,
                    new MaintenanceCheckCompletedPayloadV1(e.aircraftId().toString(), e.playerId().toString(),
                            e.check().name()));
            case AircraftPaymentRequested e -> walletCommand(e, e.playerId(), DEBIT_REQUESTED,
                    moneyRequest(e.requestId().toString(), e.playerId(), e.amount(),
                            RequestPurpose.PURCHASE.walletReason()));
            case MaintenanceCheckRequested e -> walletCommand(e, e.playerId(), DEBIT_REQUESTED,
                    moneyRequest(e.requestId().toString(), e.playerId(), e.cost(),
                            RequestPurpose.of(e.check()).walletReason()));
            case AircraftRefundRequested e -> walletCommand(e, e.playerId(), CREDIT_REQUESTED,
                    moneyRequest(e.refundRequestId().toString(), e.playerId(), e.amount(),
                            RequestPurpose.REFUND_REASON));
            // Multiple-aircraft orders (round 11, ADR 0039): the same wallet commands and reasons as one aircraft.
            case AircraftOrderPaymentRequested e -> walletCommand(e, e.playerId(), DEBIT_REQUESTED,
                    moneyRequest(e.requestId().toString(), e.playerId(), e.amount(),
                            RequestPurpose.PURCHASE.walletReason()));
            case AircraftOrderRefundRequested e -> walletCommand(e, e.playerId(), CREDIT_REQUESTED,
                    moneyRequest(e.refundRequestId().toString(), e.playerId(), e.amount(),
                            RequestPurpose.REFUND_REASON));
            case CabinConfigured e -> Optional.empty();
            case MaintenanceCheckRejected e -> Optional.empty();
            default -> throw new IllegalArgumentException("No integration mapping for " + event.getClass().getName());
        };
    }

    private static MoneyRequestPayloadV1 moneyRequest(String requestId, PlayerId playerId, Money amount, String reason) {
        return new MoneyRequestPayloadV1(requestId, playerId.toString(), amount.currency().name(), amount.amount(),
                reason);
    }

    private static Optional<OutboxMessage> fleetEvent(DomainEvent event, PlayerId playerId, String eventType,
                                                      Object payload) {
        return Optional.of(new OutboxMessage(event.eventId(), AIRCRAFT_AGGREGATE, playerId.toString(), eventType, 1,
                FleetTopics.AIRCRAFT_EVENTS, payload, event.occurredAt()));
    }

    private static Optional<OutboxMessage> walletCommand(DomainEvent event, PlayerId playerId, String eventType,
                                                         Object payload) {
        return Optional.of(new OutboxMessage(event.eventId(), WALLET_AGGREGATE, playerId.toString(), eventType, 1,
                FleetTopics.WALLET_COMMANDS, payload, event.occurredAt()));
    }
}
