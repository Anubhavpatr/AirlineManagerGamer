package com.airlinemanager.fleet.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.fleet.application.port.out.AircraftRepository;
import com.airlinemanager.fleet.application.port.out.GameClockRepository;
import com.airlinemanager.fleet.domain.model.Aircraft;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.RouteId;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Optional;

/** One aircraft, one transaction: unassigns it (reason {@code route_closed}) if it still flies the closed route. */
public class ClosedRouteUnassigner {

    private final AircraftRepository aircraft;
    private final GameClockRepository clocks;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;

    public ClosedRouteUnassigner(AircraftRepository aircraft, GameClockRepository clocks,
                                 DomainEventPublisher eventPublisher, Clock clock) {
        this.aircraft = aircraft;
        this.clocks = clocks;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Transactional
    public boolean unassign(AircraftId aircraftId, RouteId closedRoute) {
        Optional<Aircraft> found = aircraft.findByIdForUpdate(aircraftId);
        if (found.isEmpty() || !found.get().unassignFromClosedRoute(closedRoute, clocks.current(), clock.instant())) {
            return false; // reassigned or unassigned in the meantime
        }
        aircraft.save(found.get());
        eventPublisher.publish(found.get().pullDomainEvents());
        return true;
    }
}
