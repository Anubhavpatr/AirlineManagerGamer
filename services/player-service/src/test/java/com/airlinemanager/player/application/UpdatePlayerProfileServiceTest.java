package com.airlinemanager.player.application;

import com.airlinemanager.player.application.InMemoryFakes.InMemoryPlayerRepository;
import com.airlinemanager.player.application.InMemoryFakes.RecordingDomainEventPublisher;
import com.airlinemanager.player.application.port.in.PlayerProfile;
import com.airlinemanager.player.application.port.in.UpdatePlayerProfileCommand;
import com.airlinemanager.player.application.service.GetPlayerProfileService;
import com.airlinemanager.player.application.service.UpdatePlayerProfileService;
import com.airlinemanager.player.domain.event.PlayerProfileUpdated;
import com.airlinemanager.player.domain.exception.PlayerNotFoundException;
import com.airlinemanager.player.domain.model.AvatarUrl;
import com.airlinemanager.player.domain.model.DisplayName;
import com.airlinemanager.player.domain.model.Player;
import com.airlinemanager.player.domain.model.PlayerId;
import com.airlinemanager.player.domain.model.Rank;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UpdatePlayerProfileServiceTest {

    static final Instant T0 = Instant.parse("2026-12-11T04:14:51Z");
    static final Instant NOW = T0.plusSeconds(3600);

    final InMemoryPlayerRepository players = new InMemoryPlayerRepository();
    final RecordingDomainEventPublisher publisher = new RecordingDomainEventPublisher();
    final UpdatePlayerProfileService update = new UpdatePlayerProfileService(players, publisher,
            Clock.fixed(NOW, ZoneOffset.UTC));
    final GetPlayerProfileService get = new GetPlayerProfileService(players);
    final PlayerId id = new PlayerId(UUID.randomUUID());

    @BeforeEach
    void existingPlayer() {
        players.save(Player.restore(id, new DisplayName("pilot1"), null, Rank.INITIAL, T0, T0));
    }

    @Test
    void updatesProfileUnderPessimisticLockAndPublishes() {
        AvatarUrl avatar = new AvatarUrl("https://cdn.example.com/a.png");

        PlayerProfile profile = update.updateProfile(
                new UpdatePlayerProfileCommand(id, new DisplayName("Captain One"), avatar));

        assertThat(profile.displayName().value()).isEqualTo("Captain One");
        assertThat(profile.avatarUrl()).contains(avatar);
        assertThat(players.locks).containsExactly("update:" + id);
        assertThat(publisher.published).singleElement().isInstanceOf(PlayerProfileUpdated.class);
        assertThat(get.getProfile(id).displayName().value()).isEqualTo("Captain One");
    }

    @Test
    void unchangedProfilePublishesNothing() {
        update.updateProfile(new UpdatePlayerProfileCommand(id, new DisplayName("pilot1"), null));

        assertThat(publisher.published).isEmpty();
    }

    @Test
    void unknownPlayerIsNotFound() {
        PlayerId unknown = new PlayerId(UUID.randomUUID());

        assertThatThrownBy(() -> update.updateProfile(
                new UpdatePlayerProfileCommand(unknown, new DisplayName("pilot1"), null)))
                .isInstanceOf(PlayerNotFoundException.class);
        assertThatThrownBy(() -> get.getProfile(unknown)).isInstanceOf(PlayerNotFoundException.class);
    }
}
