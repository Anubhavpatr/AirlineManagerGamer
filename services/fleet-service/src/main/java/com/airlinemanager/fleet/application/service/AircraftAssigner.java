package com.airlinemanager.fleet.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.fleet.application.port.in.AircraftView;
import com.airlinemanager.fleet.application.port.in.AssignAircraftCommand;
import com.airlinemanager.fleet.application.port.out.AircraftRepository;
import com.airlinemanager.fleet.application.port.out.GameClockRepository;
import com.airlinemanager.fleet.application.port.out.RouteReplica;
import com.airlinemanager.fleet.domain.exception.RouteNotActiveException;
import com.airlinemanager.fleet.domain.model.Aircraft;
import com.airlinemanager.fleet.domain.model.GameClock;
import com.airlinemanager.fleet.domain.model.OwnedRoute;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

/**
 * The transactional half of assigning: the aircraft under {@code PESSIMISTIC_WRITE}, then the
 * replica row under a share lock (fixed order), so a concurrent route closure cannot miss this
 * assignment (ADR 0011).
 */
public class AircraftAssigner {

    private final AircraftRepository aircraft;
    private final RouteReplica replica;
    private final GameClockRepository clocks;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;

    public AircraftAssigner(AircraftRepository aircraft, RouteReplica replica, GameClockRepository clocks,
                            DomainEventPublisher eventPublisher, Clock clock) {
        this.aircraft = aircraft;
        this.replica = replica;
        this.clocks = clocks;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Transactional
    public AircraftView assign(AssignAircraftCommand command) {
        Aircraft plane = Lookups.ownAircraftForUpdate(aircraft, command.playerId(), command.aircraftId());
        OwnedRoute route = replica.findByIdForShare(command.routeId())
                .orElseThrow(() -> new RouteNotActiveException("Route " + command.routeId() + " is not active"));
        GameClock gameClock = clocks.current();
        Instant now = clock.instant();
        if (plane.assignTo(route, command.weeklyRotations(), gameClock, now)) {
            aircraft.save(plane);
            eventPublisher.publish(plane.pullDomainEvents());
        }
        return AircraftView.of(plane, gameClock, now);
    }
}
