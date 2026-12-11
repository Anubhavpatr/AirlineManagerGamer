package com.airlinemanager.player.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.player.application.port.in.PlayerProfile;
import com.airlinemanager.player.application.port.in.UpdatePlayerProfileCommand;
import com.airlinemanager.player.application.port.in.UpdatePlayerProfileUseCase;
import com.airlinemanager.player.application.port.out.PlayerRepository;
import com.airlinemanager.player.domain.exception.PlayerNotFoundException;
import com.airlinemanager.player.domain.model.Player;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

public class UpdatePlayerProfileService implements UpdatePlayerProfileUseCase {

    private final PlayerRepository players;
    private final DomainEventPublisher eventPublisher;
    private final Clock clock;

    public UpdatePlayerProfileService(PlayerRepository players, DomainEventPublisher eventPublisher, Clock clock) {
        this.players = players;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Override
    @Transactional
    public PlayerProfile updateProfile(UpdatePlayerProfileCommand command) {
        Player player = players.findByIdForUpdate(command.playerId())
                .orElseThrow(() -> new PlayerNotFoundException(command.playerId()));

        player.updateProfile(command.displayName(), command.avatarUrl(), clock.instant());

        Player saved = players.save(player);
        eventPublisher.publish(player.pullDomainEvents());
        return PlayerProfile.of(saved);
    }
}
