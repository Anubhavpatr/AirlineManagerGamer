package com.airlinemanager.network.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.network.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.network.application.port.in.WalletAnswerCommand;
import com.airlinemanager.network.application.port.out.ProcessedEvents;
import com.airlinemanager.network.application.port.out.RouteRepository;
import com.airlinemanager.network.domain.model.PaymentOutcome;
import com.airlinemanager.network.domain.model.Route;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Optional;

public class HandleWalletAnswerService implements HandleWalletAnswerUseCase {

    private final RouteRepository routes;
    private final ProcessedEvents processedEvents;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;

    public HandleWalletAnswerService(RouteRepository routes, ProcessedEvents processedEvents,
                                     DomainEventPublisher eventPublisher, Clock clock) {
        this.routes = routes;
        this.processedEvents = processedEvents;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    /** Inbox entry, route change and outbox rows commit together, or none does. */
    @Override
    @Transactional
    public Outcome handle(WalletAnswerCommand command) {
        if (!processedEvents.markProcessed(command.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        Optional<Route> found = routes.findByDebitRequestIdForUpdate(command.requestId())
                .filter(r -> r.isOwnedBy(command.playerId()));
        if (found.isEmpty()) {
            return Outcome.UNKNOWN_REQUEST; // someone else's request (another asker, a reward, …)
        }
        Route route = found.get();

        PaymentOutcome result = switch (command.kind()) {
            case DEBITED -> route.confirmPayment(command.requestId(), clock.instant());
            case DEBIT_REJECTED -> route.rejectPayment(command.requestId(), command.rejectionCode(), clock.instant());
        };
        if (result == PaymentOutcome.NO_CHANGE) {
            return Outcome.NO_CHANGE;
        }
        routes.save(route);
        eventPublisher.publish(route.pullDomainEvents());
        return switch (result) {
            case OPENED -> Outcome.OPENED;
            case CANCELLED -> Outcome.CANCELLED;
            case REFUND_REQUESTED -> Outcome.REFUND_REQUESTED;
            case NO_CHANGE -> Outcome.NO_CHANGE;
        };
    }
}
