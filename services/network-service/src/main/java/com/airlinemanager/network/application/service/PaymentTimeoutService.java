package com.airlinemanager.network.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.network.application.port.in.CancelOverduePaymentUseCase;
import com.airlinemanager.network.application.port.in.ListOverduePaymentsQuery;
import com.airlinemanager.network.application.port.out.RouteRepository;
import com.airlinemanager.network.domain.model.Route;
import com.airlinemanager.network.domain.model.RouteId;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Cancels routes whose payment never got an answer (e.g. the debit request was dead-lettered
 * because the wallet did not exist yet). Overdue routes are listed without locks; each is then
 * cancelled in its own transaction under the row lock, after checking again (ADR 0008).
 */
public class PaymentTimeoutService implements ListOverduePaymentsQuery, CancelOverduePaymentUseCase {

    /** At most this many routes per run; the next run takes the rest. */
    static final int BATCH = 100;

    private final RouteRepository routes;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;
    private final Duration timeout;

    public PaymentTimeoutService(RouteRepository routes, DomainEventPublisher eventPublisher, Clock clock,
                                 Duration timeout) {
        this.routes = routes;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
        this.timeout = Objects.requireNonNull(timeout, "timeout");
        if (timeout.isNegative() || timeout.isZero()) {
            throw new IllegalArgumentException("The payment timeout must be positive");
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<RouteId> overduePayments() {
        return routes.findPendingRequestedAtOrBefore(clock.instant().minus(timeout), BATCH);
    }

    @Override
    @Transactional
    public boolean cancelIfOverdue(RouteId routeId) {
        Optional<Route> found = routes.findByIdForUpdate(routeId);
        if (found.isEmpty()) {
            return false;
        }
        Route route = found.get();
        Instant now = clock.instant();
        if (!route.cancelIfPaymentOverdue(now, timeout)) {
            return false; // answered (or cancelled by another run) in the meantime
        }
        routes.save(route);
        eventPublisher.publish(route.pullDomainEvents());
        return true;
    }
}
