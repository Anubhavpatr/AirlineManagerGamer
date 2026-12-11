package com.airlinemanager.fleet.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.fleet.application.port.in.CheckRequestedView;
import com.airlinemanager.fleet.application.port.in.RequestCheckUseCase;
import com.airlinemanager.fleet.application.port.out.AircraftModelCatalogue;
import com.airlinemanager.fleet.application.port.out.AircraftRepository;
import com.airlinemanager.fleet.application.port.out.GameClockRepository;
import com.airlinemanager.fleet.domain.exception.ModelNotFoundException;
import com.airlinemanager.fleet.domain.model.Aircraft;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.CheckType;
import com.airlinemanager.fleet.domain.model.Money;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.RequestId;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

/**
 * Requests a check under the aircraft's row lock, so two simultaneous requests cannot both be
 * pending: the second sees the first and gets {@code fleet.payment_pending}. The cost comes from
 * the current catalogue.
 */
public class RequestCheckService implements RequestCheckUseCase {

    private final AircraftRepository aircraft;
    private final AircraftModelCatalogue catalogue;
    private final GameClockRepository clocks;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;

    public RequestCheckService(AircraftRepository aircraft, AircraftModelCatalogue catalogue,
                               GameClockRepository clocks, DomainEventPublisher eventPublisher, Clock clock) {
        this.aircraft = aircraft;
        this.catalogue = catalogue;
        this.clocks = clocks;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Override
    @Transactional
    public CheckRequestedView requestCheck(PlayerId playerId, AircraftId aircraftId, CheckType check) {
        Aircraft plane = Lookups.ownAircraftForUpdate(aircraft, playerId, aircraftId);
        Money cost = catalogue.findById(plane.model().modelId())
                .orElseThrow(() -> new ModelNotFoundException("No aircraft model " + plane.model().modelId()))
                .checkCost(check);
        plane.requestCheck(check, cost, RequestId.newId(), clocks.current(), clock.instant());
        aircraft.save(plane);
        eventPublisher.publish(plane.pullDomainEvents());
        return new CheckRequestedView(aircraftId, check, cost.amount());
    }
}
