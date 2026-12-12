package com.airlinemanager.fleet.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.fleet.application.port.in.AircraftView;
import com.airlinemanager.fleet.application.port.in.AssignAircraftCommand;
import com.airlinemanager.fleet.application.port.in.ScheduleAircraftCommand;
import com.airlinemanager.fleet.application.port.out.AircraftRepository;
import com.airlinemanager.fleet.application.port.out.GameClockRepository;
import com.airlinemanager.fleet.application.port.out.RouteReplica;
import com.airlinemanager.fleet.domain.exception.RouteNotActiveException;
import com.airlinemanager.fleet.domain.model.Aircraft;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.GameClock;
import com.airlinemanager.fleet.domain.model.OwnedRoute;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.RouteId;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

/**
 * The transactional half of assigning and scheduling. Lock order, the same for both methods: the
 * aircraft row under {@code PESSIMISTIC_WRITE}, then the route replica row under a share lock, so a
 * concurrent route closure cannot miss this assignment (ADR 0011) and an assignment and a reschedule
 * of one aircraft run one after the other (ADR 0021). The departures are saved with the aircraft
 * while its row is locked.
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
        return change(command.playerId(), command.aircraftId(), command.routeId(),
                (plane, route, gameClock, now) -> plane.assignTo(route, command.weeklyRotations(), gameClock, now));
    }

    /** Replaces the aircraft's week with the command's departures. */
    @Transactional
    public AircraftView reschedule(ScheduleAircraftCommand command) {
        return change(command.playerId(), command.aircraftId(), command.routeId(),
                (plane, route, gameClock, now) -> plane.reschedule(route, command.departures(), gameClock, now));
    }

    private AircraftView change(PlayerId playerId, AircraftId aircraftId, RouteId routeId, Change change) {
        Aircraft plane = Lookups.ownAircraftForUpdate(aircraft, playerId, aircraftId);
        OwnedRoute route = replica.findByIdForShare(routeId)
                .orElseThrow(() -> new RouteNotActiveException("Route " + routeId + " is not active"));
        GameClock gameClock = clocks.current();
        Instant now = clock.instant();
        if (change.apply(plane, route, gameClock, now)) {
            aircraft.save(plane);
            eventPublisher.publish(plane.pullDomainEvents());
        }
        return AircraftView.of(plane, gameClock, now);
    }

    @FunctionalInterface
    private interface Change {
        boolean apply(Aircraft plane, OwnedRoute route, GameClock gameClock, Instant now);
    }
}
