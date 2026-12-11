package com.airlinemanager.player.application;

import com.airlinemanager.player.application.InMemoryFakes.InMemoryPlayerRepository;
import com.airlinemanager.player.application.InMemoryFakes.InMemoryProcessedEvents;
import com.airlinemanager.player.application.InMemoryFakes.RecordingDomainEventPublisher;
import com.airlinemanager.player.application.port.in.CreatePlayerForUserAccountCommand;
import com.airlinemanager.player.application.port.in.CreatePlayerForUserAccountUseCase.Outcome;
import com.airlinemanager.player.application.service.CreatePlayerForUserAccountService;
import com.airlinemanager.player.domain.event.PlayerCreated;
import com.airlinemanager.player.domain.model.DisplayName;
import com.airlinemanager.player.domain.model.PlayerId;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CreatePlayerForUserAccountServiceTest {

    static final Instant NOW = Instant.parse("2026-12-11T04:14:51Z");

    final InMemoryPlayerRepository players = new InMemoryPlayerRepository();
    final InMemoryProcessedEvents inbox = new InMemoryProcessedEvents();
    final RecordingDomainEventPublisher publisher = new RecordingDomainEventPublisher();
    final CreatePlayerForUserAccountService service = new CreatePlayerForUserAccountService(
            players, inbox, publisher, Clock.fixed(NOW, ZoneOffset.UTC));

    final PlayerId id = new PlayerId(UUID.randomUUID());

    CreatePlayerForUserAccountCommand command(UUID eventId) {
        return new CreatePlayerForUserAccountCommand(eventId, id, new DisplayName("pilot1"));
    }

    @Test
    void createsPlayerWithUsernameAsDisplayNameAndPublishesPlayerCreated() {
        assertThat(service.createPlayer(command(UUID.randomUUID()))).isEqualTo(Outcome.CREATED);

        assertThat(players.players.get(id).displayName().value()).isEqualTo("pilot1");
        assertThat(players.players.get(id).createdAt()).isEqualTo(NOW);
        assertThat(players.locks).containsExactly("create:" + id);
        assertThat(publisher.published).singleElement().isInstanceOf(PlayerCreated.class);
    }

    @Test
    void duplicateDeliveryOfTheSameEventIsDropped() {
        UUID eventId = UUID.randomUUID();
        service.createPlayer(command(eventId));

        assertThat(service.createPlayer(command(eventId))).isEqualTo(Outcome.DUPLICATE_EVENT);
        assertThat(publisher.published).hasSize(1);
    }

    @Test
    void secondEventForAnExistingPlayerChangesNothing() {
        service.createPlayer(command(UUID.randomUUID()));

        assertThat(service.createPlayer(command(UUID.randomUUID()))).isEqualTo(Outcome.PLAYER_ALREADY_EXISTS);
        assertThat(publisher.published).hasSize(1);
        assertThat(players.players).hasSize(1);
    }
}
