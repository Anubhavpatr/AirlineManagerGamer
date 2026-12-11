package com.airlinemanager.player.domain;

import com.airlinemanager.player.domain.event.PlayerCreated;
import com.airlinemanager.player.domain.event.PlayerProfileUpdated;
import com.airlinemanager.player.domain.model.AvatarUrl;
import com.airlinemanager.player.domain.model.DisplayName;
import com.airlinemanager.player.domain.model.Player;
import com.airlinemanager.player.domain.model.PlayerId;
import com.airlinemanager.player.domain.model.Rank;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PlayerTest {

    static final Instant T0 = Instant.parse("2026-12-11T04:14:51Z");
    static final Instant T1 = T0.plusSeconds(60);
    final PlayerId id = new PlayerId(UUID.randomUUID());

    @Test
    void createStartsAtInitialRankWithoutAvatarAndRecordsPlayerCreated() {
        Player player = Player.create(id, new DisplayName("pilot1"), T0);

        assertThat(player.rank()).isEqualTo(Rank.INITIAL);
        assertThat(player.avatarUrl()).isEmpty();
        assertThat(player.createdAt()).isEqualTo(T0);
        assertThat(player.pullDomainEvents()).singleElement()
                .isInstanceOfSatisfying(PlayerCreated.class, e -> {
                    assertThat(e.playerId()).isEqualTo(id);
                    assertThat(e.displayName().value()).isEqualTo("pilot1");
                    assertThat(e.avatarUrl()).isNull();
                    assertThat(e.rank()).isEqualTo(Rank.INITIAL);
                    assertThat(e.occurredAt()).isEqualTo(T0);
                });
    }

    @Test
    void updateProfileChangesValuesAndRecordsEvent() {
        Player player = Player.restore(id, new DisplayName("pilot1"), null, Rank.INITIAL, T0, T0);
        AvatarUrl avatar = new AvatarUrl("https://cdn.example.com/a.png");

        player.updateProfile(new DisplayName("Captain One"), avatar, T1);

        assertThat(player.displayName().value()).isEqualTo("Captain One");
        assertThat(player.avatarUrl()).contains(avatar);
        assertThat(player.updatedAt()).isEqualTo(T1);
        assertThat(player.createdAt()).isEqualTo(T0);
        assertThat(player.pullDomainEvents()).singleElement()
                .isInstanceOfSatisfying(PlayerProfileUpdated.class, e -> {
                    assertThat(e.displayName().value()).isEqualTo("Captain One");
                    assertThat(e.avatarUrl()).isEqualTo(avatar);
                    assertThat(e.occurredAt()).isEqualTo(T1);
                });
    }

    @Test
    void updateProfileWithNullAvatarRemovesIt() {
        Player player = Player.restore(id, new DisplayName("pilot1"),
                new AvatarUrl("https://cdn.example.com/a.png"), Rank.INITIAL, T0, T0);

        player.updateProfile(new DisplayName("pilot1"), null, T1);

        assertThat(player.avatarUrl()).isEmpty();
        assertThat(player.pullDomainEvents()).hasSize(1);
    }

    @Test
    void unchangedProfileRecordsNothing() {
        Player player = Player.restore(id, new DisplayName("pilot1"), null, Rank.INITIAL, T0, T0);

        player.updateProfile(new DisplayName("pilot1"), null, T1);

        assertThat(player.pullDomainEvents()).isEmpty();
        assertThat(player.updatedAt()).isEqualTo(T0);
    }

    @Test
    void restoreRecordsNoEvents() {
        assertThat(Player.restore(id, new DisplayName("pilot1"), null, new Rank(3), T0, T0).pullDomainEvents())
                .isEmpty();
    }
}
