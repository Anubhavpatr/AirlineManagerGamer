package com.airlinemanager.fleet.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.fleet.application.port.in.AircraftView;
import com.airlinemanager.fleet.application.port.in.ConfigureCabinUseCase;
import com.airlinemanager.fleet.application.port.out.AircraftRepository;
import com.airlinemanager.fleet.application.port.out.GameClockRepository;
import com.airlinemanager.fleet.domain.model.Aircraft;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.CabinLayout;
import com.airlinemanager.fleet.domain.model.PlayerId;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

public class ConfigureCabinService implements ConfigureCabinUseCase {

    private final AircraftRepository aircraft;
    private final GameClockRepository clocks;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;

    public ConfigureCabinService(AircraftRepository aircraft, GameClockRepository clocks,
                                 DomainEventPublisher eventPublisher, Clock clock) {
        this.aircraft = aircraft;
        this.clocks = clocks;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Override
    @Transactional
    public AircraftView configureCabin(PlayerId playerId, AircraftId aircraftId, CabinLayout cabin) {
        Aircraft plane = Lookups.ownAircraftForUpdate(aircraft, playerId, aircraftId);
        Instant now = clock.instant();
        plane.configureCabin(cabin, now);
        aircraft.save(plane);
        eventPublisher.publish(plane.pullDomainEvents());
        return AircraftView.of(plane, clocks.current(), now);
    }
}
