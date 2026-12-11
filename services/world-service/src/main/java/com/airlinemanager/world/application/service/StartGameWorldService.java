package com.airlinemanager.world.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.world.application.port.in.StartGameWorldCommand;
import com.airlinemanager.world.application.port.in.StartGameWorldUseCase;
import com.airlinemanager.world.application.port.out.GameWorldRepository;
import com.airlinemanager.world.domain.model.GameWorld;
import com.airlinemanager.world.domain.model.GameWorldId;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

public class StartGameWorldService implements StartGameWorldUseCase {

    private final GameWorldRepository worlds;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;

    public StartGameWorldService(GameWorldRepository worlds, DomainEventPublisher eventPublisher, Clock clock) {
        this.worlds = worlds;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    /** World row and outbox row commit together, or neither does. */
    @Override
    @Transactional
    public Outcome startIfAbsent(StartGameWorldCommand command) {
        worlds.lockForStart(GameWorldId.MAIN);
        if (worlds.findById(GameWorldId.MAIN).isPresent()) {
            return Outcome.ALREADY_STARTED;
        }
        GameWorld world = GameWorld.start(GameWorldId.MAIN, command.gameEpoch(), command.speed(), clock.instant());
        worlds.save(world);
        eventPublisher.publish(world.pullDomainEvents());
        return Outcome.STARTED;
    }
}
