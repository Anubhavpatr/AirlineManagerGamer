package com.airlinemanager.fleet.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.fleet.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.fleet.application.port.in.WalletAnswerCommand;
import com.airlinemanager.fleet.application.port.out.AircraftOrderRepository;
import com.airlinemanager.fleet.application.port.out.AircraftRepository;
import com.airlinemanager.fleet.application.port.out.ProcessedEvents;
import com.airlinemanager.fleet.domain.model.Aircraft;
import com.airlinemanager.fleet.domain.model.AircraftOrder;
import com.airlinemanager.fleet.domain.model.DeliveryTimes;
import com.airlinemanager.fleet.domain.model.OrderPaymentOutcome;
import com.airlinemanager.fleet.domain.model.PaymentOutcome;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Objects;
import java.util.Optional;

/**
 * Applies the wallet's answer to an aircraft's money request under the aircraft's row lock. A paid
 * purchase schedules the delivery with the configured {@link DeliveryTimes} (ADR 0020).
 *
 * <p>When no aircraft made the request, the answer may be for a multiple-aircraft order (ADR 0039): the
 * order is then found by its request id under {@code PESSIMISTIC_WRITE} and moves {@code PAID} or
 * {@code REJECTED}; a late debit of a timed-out order is refunded once. Lock order: the aircraft lookup
 * first, then the order; only one row is ever changed. One inbox row per message either way.
 */
public class HandleWalletAnswerService implements HandleWalletAnswerUseCase {

    private final AircraftRepository aircraft;
    private final AircraftOrderRepository orders;
    private final ProcessedEvents processedEvents;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;
    private final DeliveryTimes deliveryTimes;

    public HandleWalletAnswerService(AircraftRepository aircraft, AircraftOrderRepository orders,
                                     ProcessedEvents processedEvents, DomainEventPublisher eventPublisher, Clock clock,
                                     DeliveryTimes deliveryTimes) {
        this.aircraft = aircraft;
        this.orders = Objects.requireNonNull(orders, "orders");
        this.processedEvents = processedEvents;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
        this.deliveryTimes = Objects.requireNonNull(deliveryTimes, "deliveryTimes");
    }

    /** Inbox entry, aircraft change and outbox rows commit together, or none does. */
    @Override
    @Transactional
    public Outcome handle(WalletAnswerCommand command) {
        if (!processedEvents.markProcessed(command.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        Optional<Aircraft> found = aircraft.findByRequestIdForUpdate(command.requestId())
                .filter(a -> a.isOwnedBy(command.playerId()));
        if (found.isEmpty()) {
            return handleOrder(command);
        }
        Aircraft plane = found.get();
        PaymentOutcome result = switch (command.kind()) {
            case DEBITED -> plane.confirmPayment(command.requestId(), deliveryTimes, clock.instant());
            case DEBIT_REJECTED -> plane.rejectPayment(command.requestId(), command.rejectionCode(), clock.instant());
        };
        if (result == PaymentOutcome.NO_CHANGE) {
            return Outcome.NO_CHANGE;
        }
        aircraft.save(plane);
        eventPublisher.publish(plane.pullDomainEvents());
        return switch (result) {
            case DELIVERY_SCHEDULED -> Outcome.DELIVERY_SCHEDULED;
            case ORDER_CANCELLED -> Outcome.ORDER_CANCELLED;
            case CHECK_COMPLETED -> Outcome.CHECK_COMPLETED;
            case CHECK_REJECTED -> Outcome.CHECK_REJECTED;
            case REFUND_REQUESTED -> Outcome.REFUND_REQUESTED;
            case NO_CHANGE -> Outcome.NO_CHANGE;
        };
    }

    private Outcome handleOrder(WalletAnswerCommand command) {
        Optional<AircraftOrder> found = orders.findByRequestIdForUpdate(command.requestId())
                .filter(o -> o.isOwnedBy(command.playerId()));
        if (found.isEmpty()) {
            return Outcome.UNKNOWN_REQUEST; // someone else's request (network, a reward, …)
        }
        AircraftOrder order = found.get();
        OrderPaymentOutcome result = switch (command.kind()) {
            case DEBITED -> order.confirmPayment(command.requestId(), clock.instant());
            case DEBIT_REJECTED -> order.rejectPayment(command.requestId(), clock.instant());
        };
        if (result == OrderPaymentOutcome.NO_CHANGE) {
            return Outcome.NO_CHANGE;
        }
        orders.save(order);
        eventPublisher.publish(order.pullDomainEvents());
        return switch (result) {
            case PAID -> Outcome.ORDER_PAID;
            case REJECTED -> Outcome.ORDER_REJECTED;
            case REFUND_REQUESTED -> Outcome.REFUND_REQUESTED;
            case NO_CHANGE -> Outcome.NO_CHANGE;
        };
    }
}
