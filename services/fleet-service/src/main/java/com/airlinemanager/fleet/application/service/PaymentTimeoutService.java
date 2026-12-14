package com.airlinemanager.fleet.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.fleet.application.port.in.ExpireOverduePaymentUseCase;
import com.airlinemanager.fleet.application.port.in.ListOverduePaymentsQuery;
import com.airlinemanager.fleet.application.port.in.OverdueBatch;
import com.airlinemanager.fleet.application.port.out.AircraftOrderRepository;
import com.airlinemanager.fleet.application.port.out.AircraftRepository;
import com.airlinemanager.fleet.domain.model.Aircraft;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.AircraftOrder;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Expires money requests that never got an answer (e.g. the debit was dead-lettered because the
 * wallet did not exist yet), ADR 0011.
 *
 * <p>The job path is {@link #expireOverdueBatch}: one short transaction per batch of at most 25
 * aircraft, claimed with {@code FOR UPDATE SKIP LOCKED} so several replicas take disjoint rows, and
 * each one checked again by the domain ({@code expireOverduePayment}) before it changes (ADR 0019).
 * Lock order: aircraft rows only, oldest request first.
 *
 * <p>Multiple-aircraft orders (ADR 0039) have their own claim, {@link #expireOverdueOrderBatch}: the same
 * rules on {@code aircraft_order} rows ({@code PAYMENT_PENDING} past the same timeout → {@code TIMED_OUT}),
 * in transactions of their own (never together with aircraft rows). Lock order: order rows only, oldest first.
 */
public class PaymentTimeoutService implements ListOverduePaymentsQuery, ExpireOverduePaymentUseCase {

    /** At most this many aircraft per run; the next run takes the rest. */
    static final int BATCH = 100;

    private final AircraftRepository aircraft;
    private final AircraftOrderRepository orders;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;
    private final Duration timeout;

    public PaymentTimeoutService(AircraftRepository aircraft, AircraftOrderRepository orders,
                                 DomainEventPublisher eventPublisher, Clock clock, Duration timeout) {
        this.aircraft = aircraft;
        this.orders = Objects.requireNonNull(orders, "orders");
        this.eventPublisher = eventPublisher;
        this.clock = clock;
        this.timeout = Objects.requireNonNull(timeout, "timeout");
        if (timeout.isNegative() || timeout.isZero()) {
            throw new IllegalArgumentException("The payment timeout must be positive");
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<AircraftId> overduePayments() {
        return aircraft.findWithPendingRequestAtOrBefore(clock.instant().minus(timeout), BATCH);
    }

    @Override
    @Transactional
    public OverdueBatch expireOverdueBatch(int limit) {
        if (limit < 1 || limit > MAX_BATCH) {
            throw new IllegalArgumentException("The batch limit must be 1 to " + MAX_BATCH);
        }
        Instant now = clock.instant();
        List<Aircraft> claimed = aircraft.findOverdueForUpdateSkipLocked(now.minus(timeout), limit);
        int expired = 0;
        for (Aircraft plane : claimed) {
            if (plane.expireOverduePayment(now, timeout)) {
                aircraft.save(plane);
                eventPublisher.publish(plane.pullDomainEvents());
                expired++;
            }
        }
        return new OverdueBatch(claimed.size(), expired);
    }

    @Override
    @Transactional
    public OverdueBatch expireOverdueOrderBatch(int limit) {
        if (limit < 1 || limit > MAX_BATCH) {
            throw new IllegalArgumentException("The batch limit must be 1 to " + MAX_BATCH);
        }
        Instant now = clock.instant();
        List<AircraftOrder> claimed = orders.findOverdueForUpdateSkipLocked(now.minus(timeout), limit);
        int expired = 0;
        for (AircraftOrder order : claimed) {
            if (order.expireOverduePayment(now, timeout)) {
                orders.save(order);
                eventPublisher.publish(order.pullDomainEvents());
                expired++;
            }
        }
        return new OverdueBatch(claimed.size(), expired);
    }

    @Override
    @Transactional
    public boolean expireIfOverdue(AircraftId aircraftId) {
        Optional<Aircraft> found = aircraft.findByIdForUpdate(aircraftId);
        if (found.isEmpty() || !found.get().expireOverduePayment(clock.instant(), timeout)) {
            return false; // answered (or expired by another run) in the meantime
        }
        aircraft.save(found.get());
        eventPublisher.publish(found.get().pullDomainEvents());
        return true;
    }
}
