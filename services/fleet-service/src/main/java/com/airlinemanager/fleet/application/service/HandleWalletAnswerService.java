package com.airlinemanager.fleet.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.fleet.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.fleet.application.port.in.WalletAnswerCommand;
import com.airlinemanager.fleet.application.port.out.AircraftRepository;
import com.airlinemanager.fleet.application.port.out.ProcessedEvents;
import com.airlinemanager.fleet.domain.model.Aircraft;
import com.airlinemanager.fleet.domain.model.DeliveryTimes;
import com.airlinemanager.fleet.domain.model.PaymentOutcome;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Objects;
import java.util.Optional;

/**
 * Applies the wallet's answer to an aircraft's money request under the aircraft's row lock. A paid
 * purchase schedules the delivery with the configured {@link DeliveryTimes} (ADR 0020).
 */
public class HandleWalletAnswerService implements HandleWalletAnswerUseCase {

    private final AircraftRepository aircraft;
    private final ProcessedEvents processedEvents;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;
    private final DeliveryTimes deliveryTimes;

    public HandleWalletAnswerService(AircraftRepository aircraft, ProcessedEvents processedEvents,
                                     DomainEventPublisher eventPublisher, Clock clock, DeliveryTimes deliveryTimes) {
        this.aircraft = aircraft;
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
            return Outcome.UNKNOWN_REQUEST; // someone else's request (network, a reward, …)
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
}
