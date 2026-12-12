package com.airlinemanager.fleet.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.fleet.application.port.in.DeliverAircraftUseCase;
import com.airlinemanager.fleet.application.port.in.DeliveryBatch;
import com.airlinemanager.fleet.application.port.out.AircraftRepository;
import com.airlinemanager.fleet.domain.model.Aircraft;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

/**
 * Delivers paid aircraft once their delivery is due (ADR 0020). One short transaction per batch of
 * at most 25 aircraft, claimed with {@code FOR UPDATE SKIP LOCKED} so several replicas take disjoint
 * rows; the domain re-checks each one ({@code deliver(now)}) before it changes (ADR 0019). Lock
 * order: aircraft rows only, earliest due first.
 */
public class DeliveryService implements DeliverAircraftUseCase {

    private final AircraftRepository aircraft;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;

    public DeliveryService(AircraftRepository aircraft, DomainEventPublisher eventPublisher, Clock clock) {
        this.aircraft = aircraft;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Override
    @Transactional
    public DeliveryBatch deliverDueBatch(int limit) {
        if (limit < 1 || limit > MAX_BATCH) {
            throw new IllegalArgumentException("The batch limit must be 1 to " + MAX_BATCH);
        }
        Instant now = clock.instant();
        List<Aircraft> claimed = aircraft.findDeliveryDueForUpdateSkipLocked(now, limit);
        int delivered = 0;
        for (Aircraft plane : claimed) {
            if (plane.deliver(now)) {
                aircraft.save(plane);
                eventPublisher.publish(plane.pullDomainEvents());
                delivered++;
            }
        }
        return new DeliveryBatch(claimed.size(), delivered);
    }
}
