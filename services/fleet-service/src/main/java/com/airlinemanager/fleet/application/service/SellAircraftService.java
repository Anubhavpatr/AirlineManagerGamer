package com.airlinemanager.fleet.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.fleet.application.port.in.SaleView;
import com.airlinemanager.fleet.application.port.in.SellAircraftCommand;
import com.airlinemanager.fleet.application.port.in.SellAircraftUseCase;
import com.airlinemanager.fleet.application.port.out.AircraftRepository;
import com.airlinemanager.fleet.application.port.out.GameClockRepository;
import com.airlinemanager.fleet.domain.model.Aircraft;
import com.airlinemanager.fleet.domain.model.RequestId;
import com.airlinemanager.fleet.domain.model.SaleQuote;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

/**
 * Sells an aircraft under its row lock ({@code PESSIMISTIC_WRITE}): the value is computed again there
 * and compared with the player's {@code minValue} (compare-and-set), and a concurrent assignment,
 * cabin change, check or wallet answer on the same aircraft waits or sees {@code SOLD}. One
 * transaction, one aggregate; the sale event and the wallet credit go to the outbox with it (ADR 0020).
 */
public class SellAircraftService implements SellAircraftUseCase {

    private final AircraftRepository aircraft;
    private final GameClockRepository clocks;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;

    public SellAircraftService(AircraftRepository aircraft, GameClockRepository clocks,
                               DomainEventPublisher eventPublisher, Clock clock) {
        this.aircraft = aircraft;
        this.clocks = clocks;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Override
    @Transactional
    public SaleView sell(SellAircraftCommand command) {
        Aircraft plane = Lookups.ownAircraftForUpdate(aircraft, command.playerId(), command.aircraftId());
        RequestId requestId = RequestId.newId();
        SaleQuote sold = plane.sell(command.minValue(), requestId, clocks.current(), clock.instant());
        aircraft.save(plane);
        eventPublisher.publish(plane.pullDomainEvents());
        return new SaleView(plane.id(), sold.value(), requestId);
    }
}
