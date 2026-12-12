package com.airlinemanager.fleet.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.fleet.application.port.in.ListAssignedAircraftQuery;
import com.airlinemanager.fleet.application.port.in.UnassignWornOutAircraftUseCase;
import com.airlinemanager.fleet.application.port.out.AircraftRepository;
import com.airlinemanager.fleet.application.port.out.GameClockRepository;
import com.airlinemanager.fleet.domain.model.Aircraft;
import com.airlinemanager.fleet.domain.model.AircraftId;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.Optional;

/**
 * Enforces the take-off limit: an assigned aircraft whose derived wear reached 80 % loses its
 * route ({@code worn_out}). One aircraft per transaction, claimed with {@code FOR UPDATE SKIP LOCKED}:
 * an aircraft another transaction holds (a player's change, another replica's run) is skipped and
 * checked again next run (ADR 0011, ADR 0019). The domain re-checks the wear under the lock.
 */
public class WornOutService implements ListAssignedAircraftQuery, UnassignWornOutAircraftUseCase {

    private final AircraftRepository aircraft;
    private final GameClockRepository clocks;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;

    public WornOutService(AircraftRepository aircraft, GameClockRepository clocks, DomainEventPublisher eventPublisher,
                          Clock clock) {
        this.aircraft = aircraft;
        this.clocks = clocks;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public List<AircraftId> assignedAircraft(AircraftId after, int limit) {
        return aircraft.findAssigned(after, limit);
    }

    @Override
    @Transactional
    public boolean unassignIfWornOut(AircraftId aircraftId) {
        Optional<Aircraft> found = aircraft.findByIdForUpdateSkipLocked(aircraftId);
        if (found.isEmpty() || !found.get().unassignIfWornOut(clocks.current(), clock.instant())) {
            return false;
        }
        aircraft.save(found.get());
        eventPublisher.publish(found.get().pullDomainEvents());
        return true;
    }
}
