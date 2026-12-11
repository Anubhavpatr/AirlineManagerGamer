package com.airlinemanager.fleet.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.fleet.application.port.in.ExpireOverduePaymentUseCase;
import com.airlinemanager.fleet.application.port.in.ListOverduePaymentsQuery;
import com.airlinemanager.fleet.application.port.out.AircraftRepository;
import com.airlinemanager.fleet.domain.model.Aircraft;
import com.airlinemanager.fleet.domain.model.AircraftId;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Expires money requests that never got an answer (e.g. the debit was dead-lettered because the
 * wallet did not exist yet). Overdue aircraft are listed without locks; each is then handled in its
 * own transaction under the row lock, after checking again (ADR 0011).
 */
public class PaymentTimeoutService implements ListOverduePaymentsQuery, ExpireOverduePaymentUseCase {

    /** At most this many aircraft per run; the next run takes the rest. */
    static final int BATCH = 100;

    private final AircraftRepository aircraft;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;
    private final Duration timeout;

    public PaymentTimeoutService(AircraftRepository aircraft, DomainEventPublisher eventPublisher, Clock clock,
                                 Duration timeout) {
        this.aircraft = aircraft;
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
