package com.airlinemanager.fleet.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.fleet.application.port.in.AircraftView;
import com.airlinemanager.fleet.application.port.in.OrderAircraftCommand;
import com.airlinemanager.fleet.application.port.in.OrderAircraftUseCase;
import com.airlinemanager.fleet.application.port.out.AircraftModelCatalogue;
import com.airlinemanager.fleet.application.port.out.AircraftRepository;
import com.airlinemanager.fleet.application.port.out.ModelUnlocks;
import com.airlinemanager.fleet.domain.exception.ModelNotFoundException;
import com.airlinemanager.fleet.domain.model.Aircraft;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.AircraftModel;
import com.airlinemanager.fleet.domain.model.GameClock;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.Registration;
import com.airlinemanager.fleet.domain.model.RequestId;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.random.RandomGenerator;

/**
 * Orders an aircraft: research gate, registration lock, unique registration, new aircraft and its two outbox
 * rows ({@code fleet.AircraftOrdered} and {@code wallet.DebitRequested}), all in one transaction.
 *
 * <p>The research gate (round 8, ADR 0028) reads fleet's own replica {@code player_unlocked_model} inside this
 * transaction: no remote call (R2). It takes no lock: unlocks are only ever added, so a read that misses an
 * unlock committed a moment later only refuses an order the player can retry.
 */
public class OrderAircraftService implements OrderAircraftUseCase {

    static final int MAX_REGISTRATION_ATTEMPTS = 50;

    private final AircraftModelCatalogue catalogue;
    private final AircraftRepository aircraft;
    private final ModelUnlocks unlocks;
    private final DomainEventPublisher eventPublisher;
    private final RandomGenerator random;
    private final Clock clock;

    public OrderAircraftService(AircraftModelCatalogue catalogue, AircraftRepository aircraft, ModelUnlocks unlocks,
                                DomainEventPublisher eventPublisher, RandomGenerator random, Clock clock) {
        this.catalogue = catalogue;
        this.aircraft = aircraft;
        this.unlocks = unlocks;
        this.eventPublisher = eventPublisher;
        this.random = random;
        this.clock = clock;
    }

    @Override
    @Transactional
    public AircraftView order(OrderAircraftCommand command) {
        AircraftModel model = catalogue.findById(command.modelId())
                .orElseThrow(() -> new ModelNotFoundException("No aircraft model " + command.modelId()));
        command.cabin().requireFits(model.snapshot()); // fail before taking the lock
        if (model.isGated()) {
            model.requireUnlockedFor(unlocks.unlockedBy(command.playerId())); // fleet.model_locked (409)
        }

        // Lock first: a concurrent order of the same player waits here until this one commits,
        // then sees its registration in the check below.
        aircraft.lockRegistrations(command.playerId());
        Registration registration = freeRegistration(command.playerId());
        Instant now = clock.instant();
        Aircraft ordered = Aircraft.order(AircraftId.newId(), command.playerId(), model, command.cabin(),
                registration, RequestId.newId(), now);
        aircraft.save(ordered);
        eventPublisher.publish(ordered.pullDomainEvents());
        return AircraftView.of(ordered, GameClock.notStarted(), now);
    }

    private Registration freeRegistration(PlayerId playerId) {
        for (int i = 0; i < MAX_REGISTRATION_ATTEMPTS; i++) {
            Registration candidate = Registration.random(random);
            if (!aircraft.registrationExists(playerId, candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("No free registration found for player " + playerId);
    }
}
