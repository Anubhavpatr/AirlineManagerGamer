package com.airlinemanager.cargo.application.service;

import com.airlinemanager.cargo.application.port.in.CargoServicesView;
import com.airlinemanager.cargo.application.port.in.ChangeCargoServiceUseCase;
import com.airlinemanager.cargo.application.port.out.CargoServicesRepository;
import com.airlinemanager.cargo.application.port.out.CargoUnlockRepository;
import com.airlinemanager.cargo.application.port.out.DomainEventPublisher;
import com.airlinemanager.cargo.application.port.out.GameClockRepository;
import com.airlinemanager.cargo.domain.exception.UnknownCargoServiceException;
import com.airlinemanager.cargo.domain.model.CargoServiceId;
import com.airlinemanager.cargo.domain.model.CargoServices;
import com.airlinemanager.cargo.domain.model.CargoUnlocks;
import com.airlinemanager.cargo.domain.model.GameCalendar;
import com.airlinemanager.cargo.domain.model.PlayerId;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

/**
 * Changes a cargo service from the next game day and publishes the new passenger demand penalty when it changes.
 * One lock: the player's {@code cargo_services} row ({@code PESSIMISTIC_WRITE}; the first one is created under the
 * advisory xact lock {@code cargo.services:<playerId>}). Until research has opened cargo every request is refused,
 * whatever it asks for.
 */
public class ChangeCargoServiceService implements ChangeCargoServiceUseCase {

    private final CargoServicesRepository services;
    private final CargoUnlockRepository unlocks;
    private final GameClockRepository clocks;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;

    public ChangeCargoServiceService(CargoServicesRepository services, CargoUnlockRepository unlocks,
                                     GameClockRepository clocks, DomainEventPublisher eventPublisher, Clock clock) {
        this.services = services;
        this.unlocks = unlocks;
        this.clocks = clocks;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Override
    @Transactional
    public CargoServicesView change(PlayerId playerId, String serviceId, Integer setting) {
        CargoUnlocks unlocked = unlocks.findByPlayer(playerId);
        unlocked.requireCargo();
        CargoServiceId service = CargoServiceId.parseOrNull(serviceId);
        if (service == null) {
            throw new UnknownCargoServiceException(serviceId);
        }
        CargoServices own = services.findOrCreateForUpdate(playerId);
        Instant now = clock.instant();
        Instant gameNow = clocks.current().gameTimeAt(now);
        if (own.change(service, setting, unlocked, CargoServices.CHANGE_COOLDOWN, gameNow, now).isPresent()) {
            services.save(own);
            eventPublisher.publish(own.pullDomainEvents());
        }
        return CargoServicesView.of(own, unlocked, GameCalendar.dayOf(gameNow), gameNow);
    }
}
