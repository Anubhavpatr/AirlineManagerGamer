package com.airlinemanager.network.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.network.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.network.application.port.in.WalletAnswerCommand;
import com.airlinemanager.network.application.port.out.HubRepository;
import com.airlinemanager.network.application.port.out.ProcessedEvents;
import com.airlinemanager.network.application.port.out.RouteAuditRepository;
import com.airlinemanager.network.application.port.out.RouteRepository;
import com.airlinemanager.network.domain.model.DemandEstimator;
import com.airlinemanager.network.domain.model.Hub;
import com.airlinemanager.network.domain.model.PaymentOutcome;
import com.airlinemanager.network.domain.model.Route;
import com.airlinemanager.network.domain.model.RouteAudit;
import com.airlinemanager.network.domain.model.RoutePricing;
import com.airlinemanager.network.domain.model.RouteQuote;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

/**
 * Applies a wallet answer to whatever asked for the money: a route, a hub or an audit, found by the
 * debit request id under {@code PESSIMISTIC_WRITE}. Only one of them can match, so one aggregate
 * changes per transaction (ADR 0015).
 */
public class HandleWalletAnswerService implements HandleWalletAnswerUseCase {

    private final RouteRepository routes;
    private final HubRepository hubs;
    private final RouteAuditRepository audits;
    private final ProcessedEvents processedEvents;
    private final DomainEventPublisher eventPublisher;
    private final RoutePricing routePricing;
    private final DemandEstimator demandEstimator;
    private final Clock clock;

    public HandleWalletAnswerService(RouteRepository routes, HubRepository hubs, RouteAuditRepository audits,
                                     ProcessedEvents processedEvents, DomainEventPublisher eventPublisher,
                                     RoutePricing routePricing, DemandEstimator demandEstimator, Clock clock) {
        this.routes = routes;
        this.hubs = hubs;
        this.audits = audits;
        this.processedEvents = processedEvents;
        this.eventPublisher = eventPublisher;
        this.routePricing = routePricing;
        this.demandEstimator = demandEstimator;
        this.clock = clock;
    }

    /** Inbox entry, aggregate change and outbox rows commit together, or none does. */
    @Override
    @Transactional
    public Outcome handle(WalletAnswerCommand command) {
        if (!processedEvents.markProcessed(command.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        Optional<Route> route = routes.findByDebitRequestIdForUpdate(command.requestId())
                .filter(r -> r.isOwnedBy(command.playerId()));
        if (route.isPresent()) {
            return onRoute(route.get(), command);
        }
        Optional<Hub> hub = hubs.findByDebitRequestIdForUpdate(command.requestId())
                .filter(h -> h.isOwnedBy(command.playerId()));
        if (hub.isPresent()) {
            return onHub(hub.get(), command);
        }
        Optional<RouteAudit> audit = audits.findByDebitRequestIdForUpdate(command.requestId())
                .filter(a -> a.isOwnedBy(command.playerId()));
        if (audit.isPresent()) {
            return onAudit(audit.get(), command);
        }
        return Outcome.UNKNOWN_REQUEST; // someone else's request (another asker, a reward, …)
    }

    private Outcome onRoute(Route route, WalletAnswerCommand command) {
        Instant now = clock.instant();
        PaymentOutcome result = switch (command.kind()) {
            case DEBITED -> route.confirmPayment(command.requestId(), now);
            case DEBIT_REJECTED -> route.rejectPayment(command.requestId(), command.rejectionCode(), now);
        };
        if (result != PaymentOutcome.NO_CHANGE) {
            routes.save(route);
            eventPublisher.publish(route.pullDomainEvents());
        }
        return toOutcome(result);
    }

    private Outcome onHub(Hub hub, WalletAnswerCommand command) {
        Instant now = clock.instant();
        PaymentOutcome result = switch (command.kind()) {
            case DEBITED -> hub.confirmPayment(command.requestId(), now);
            case DEBIT_REJECTED -> hub.rejectPayment(command.requestId(), command.rejectionCode(), now);
        };
        if (result != PaymentOutcome.NO_CHANGE) {
            hubs.save(hub);
            eventPublisher.publish(hub.pullDomainEvents());
        }
        return toOutcome(result);
    }

    /** A confirmed fee completes the audit with the route quote of this moment (the hub's count now). */
    private Outcome onAudit(RouteAudit audit, WalletAnswerCommand command) {
        Instant now = clock.instant();
        PaymentOutcome result = switch (command.kind()) {
            case DEBITED -> audit.confirmPayment(command.requestId(), quoteNow(audit), demandEstimator, now);
            case DEBIT_REJECTED -> audit.rejectPayment(command.requestId(), command.rejectionCode(), now);
        };
        if (result != PaymentOutcome.NO_CHANGE) {
            audits.save(audit);
            eventPublisher.publish(audit.pullDomainEvents());
        }
        return toOutcome(result);
    }

    private RouteQuote quoteNow(RouteAudit audit) {
        if (!audit.awaitsPayment()) {
            return null; // not needed: a late or repeated answer
        }
        return routePricing.quote(audit.distanceKm(), routes.countOpenedAtHub(audit.hubId()));
    }

    private static Outcome toOutcome(PaymentOutcome result) {
        return switch (result) {
            case OPENED -> Outcome.OPENED;
            case CANCELLED -> Outcome.CANCELLED;
            case REFUND_REQUESTED -> Outcome.REFUND_REQUESTED;
            case NO_CHANGE -> Outcome.NO_CHANGE;
        };
    }
}
