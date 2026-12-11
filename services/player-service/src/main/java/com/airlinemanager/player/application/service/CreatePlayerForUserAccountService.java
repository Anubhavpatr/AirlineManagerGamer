package com.airlinemanager.player.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.player.application.port.in.CreatePlayerForUserAccountCommand;
import com.airlinemanager.player.application.port.in.CreatePlayerForUserAccountUseCase;
import com.airlinemanager.player.application.port.out.PlayerRepository;
import com.airlinemanager.player.application.port.out.ProcessedEvents;
import com.airlinemanager.player.domain.model.Player;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

public class CreatePlayerForUserAccountService implements CreatePlayerForUserAccountUseCase {

    private final PlayerRepository players;
    private final ProcessedEvents processedEvents;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;

    public CreatePlayerForUserAccountService(PlayerRepository players, ProcessedEvents processedEvents,
                                             DomainEventPublisher eventPublisher, Clock clock) {
        this.players = players;
        this.processedEvents = processedEvents;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    /** Inbox entry, player row and outbox row commit together, or none of them does. */
    @Override
    @Transactional
    public Outcome createPlayer(CreatePlayerForUserAccountCommand command) {
        if (!processedEvents.markProcessed(command.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        players.lockForCreation(command.playerId());
        if (players.exists(command.playerId())) {
            return Outcome.PLAYER_ALREADY_EXISTS;
        }

        Player player = Player.create(command.playerId(), command.initialDisplayName(), clock.instant());
        players.save(player);
        eventPublisher.publish(player.pullDomainEvents());
        return Outcome.CREATED;
    }
}
