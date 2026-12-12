package com.airlinemanager.network.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.network.application.port.in.CancelOverduePaymentUseCase;
import com.airlinemanager.network.application.port.in.ListOverduePaymentsQuery;
import com.airlinemanager.network.application.port.in.OverdueBatch;
import com.airlinemanager.network.application.port.in.OverduePayment;
import com.airlinemanager.network.application.port.in.OverduePayment.Kind;
import com.airlinemanager.network.application.port.out.HubRepository;
import com.airlinemanager.network.application.port.out.RouteAuditRepository;
import com.airlinemanager.network.application.port.out.RouteRepository;
import com.airlinemanager.network.domain.model.AuditId;
import com.airlinemanager.network.domain.model.Hub;
import com.airlinemanager.network.domain.model.HubId;
import com.airlinemanager.network.domain.model.Route;
import com.airlinemanager.network.domain.model.RouteAudit;
import com.airlinemanager.network.domain.model.RouteId;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Cancels routes, hub purchases and audits whose payment never got an answer (e.g. the debit
 * request was dead-lettered because the wallet did not exist yet), ADR 0008, ADR 0015.
 *
 * <p>The job path is {@link #cancelOverdueBatch}: one short transaction per kind and batch of at most
 * 25 rows, claimed with {@code FOR UPDATE SKIP LOCKED} so several replicas take disjoint rows, and
 * each row checked again by the domain ({@code cancelIfPaymentOverdue}) before it is cancelled
 * (ADR 0019). Lock order: only rows of one table per transaction, in {@code requested_at, id} order.
 */
public class PaymentTimeoutService implements ListOverduePaymentsQuery, CancelOverduePaymentUseCase {

    /** At most this many of each kind per run; the next run takes the rest. */
    static final int BATCH = 100;

    private final RouteRepository routes;
    private final HubRepository hubs;
    private final RouteAuditRepository audits;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;
    private final Duration timeout;

    public PaymentTimeoutService(RouteRepository routes, HubRepository hubs, RouteAuditRepository audits,
                                 DomainEventPublisher eventPublisher, Clock clock, Duration timeout) {
        this.routes = routes;
        this.hubs = hubs;
        this.audits = audits;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
        this.timeout = Objects.requireNonNull(timeout, "timeout");
        if (timeout.isNegative() || timeout.isZero()) {
            throw new IllegalArgumentException("The payment timeout must be positive");
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<OverduePayment> overduePayments() {
        Instant cutoff = clock.instant().minus(timeout);
        List<OverduePayment> overdue = new ArrayList<>();
        routes.findPendingRequestedAtOrBefore(cutoff, BATCH)
                .forEach(id -> overdue.add(new OverduePayment(Kind.ROUTE, id.value())));
        hubs.findPendingRequestedAtOrBefore(cutoff, BATCH)
                .forEach(id -> overdue.add(new OverduePayment(Kind.HUB, id.value())));
        audits.findPendingRequestedAtOrBefore(cutoff, BATCH)
                .forEach(id -> overdue.add(new OverduePayment(Kind.AUDIT, id.value())));
        return overdue;
    }

    @Override
    @Transactional
    public OverdueBatch cancelOverdueBatch(Kind kind, int limit) {
        if (limit < 1 || limit > MAX_BATCH) {
            throw new IllegalArgumentException("The batch limit must be 1 to " + MAX_BATCH);
        }
        Instant now = clock.instant();
        Instant cutoff = now.minus(timeout);
        return switch (kind) {
            case ROUTE -> cancelEach(routes.findOverdueForUpdateSkipLocked(cutoff, limit), route -> {
                if (!route.cancelIfPaymentOverdue(now, timeout)) {
                    return false;
                }
                routes.save(route);
                eventPublisher.publish(route.pullDomainEvents());
                return true;
            });
            case HUB -> cancelEach(hubs.findOverdueForUpdateSkipLocked(cutoff, limit), hub -> {
                if (!hub.cancelIfPaymentOverdue(now, timeout)) {
                    return false;
                }
                hubs.save(hub);
                eventPublisher.publish(hub.pullDomainEvents());
                return true;
            });
            case AUDIT -> cancelEach(audits.findOverdueForUpdateSkipLocked(cutoff, limit), audit -> {
                if (!audit.cancelIfPaymentOverdue(now, timeout)) {
                    return false;
                }
                audits.save(audit);
                eventPublisher.publish(audit.pullDomainEvents());
                return true;
            });
        };
    }

    private static <T> OverdueBatch cancelEach(List<T> claimed, Predicate<T> cancel) {
        int cancelled = 0;
        for (T item : claimed) {
            if (cancel.test(item)) {
                cancelled++;
            }
        }
        return new OverdueBatch(claimed.size(), cancelled);
    }

    @Override
    @Transactional
    public boolean cancelIfOverdue(OverduePayment payment) {
        Instant now = clock.instant();
        switch (payment.kind()) {
            case ROUTE -> {
                Optional<Route> route = routes.findByIdForUpdate(new RouteId(payment.id()));
                if (route.isEmpty() || !route.get().cancelIfPaymentOverdue(now, timeout)) {
                    return false; // answered (or cancelled by another run) in the meantime
                }
                routes.save(route.get());
                eventPublisher.publish(route.get().pullDomainEvents());
            }
            case HUB -> {
                Optional<Hub> hub = hubs.findByIdForUpdate(new HubId(payment.id()));
                if (hub.isEmpty() || !hub.get().cancelIfPaymentOverdue(now, timeout)) {
                    return false;
                }
                hubs.save(hub.get());
                eventPublisher.publish(hub.get().pullDomainEvents());
            }
            case AUDIT -> {
                Optional<RouteAudit> audit = audits.findByIdForUpdate(new AuditId(payment.id()));
                if (audit.isEmpty() || !audit.get().cancelIfPaymentOverdue(now, timeout)) {
                    return false;
                }
                audits.save(audit.get());
                eventPublisher.publish(audit.get().pullDomainEvents());
            }
        }
        return true;
    }
}
