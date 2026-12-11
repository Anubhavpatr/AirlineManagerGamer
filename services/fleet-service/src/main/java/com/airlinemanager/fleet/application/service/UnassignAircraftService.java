package com.airlinemanager.fleet.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.fleet.application.port.in.UnassignAircraftUseCase;
import com.airlinemanager.fleet.application.port.out.AircraftRepository;
import com.airlinemanager.fleet.application.port.out.GameClockRepository;
import com.airlinemanager.fleet.domain.model.Aircraft;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.UnassignReason;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

public class UnassignAircraftService implements UnassignAircraftUseCase {

    private final AircraftRepository aircraft;
    private final GameClockRepository clocks;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;

    public UnassignAircraftService(AircraftRepository aircraft, GameClockRepository clocks,
                                   DomainEventPublisher eventPublisher, Clock clock) {
        this.aircraft = aircraft;
        this.clocks = clocks;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void unassign(PlayerId playerId, AircraftId aircraftId) {
        Aircraft plane = Lookups.ownAircraftForUpdate(aircraft, playerId, aircraftId);
        if (plane.unassign(UnassignReason.PLAYER, clocks.current(), clock.instant())) {
            aircraft.save(plane);
            eventPublisher.publish(plane.pullDomainEvents());
        }
    }
}
