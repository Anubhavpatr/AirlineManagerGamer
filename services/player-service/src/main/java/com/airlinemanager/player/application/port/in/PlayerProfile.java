package com.airlinemanager.player.application.port.in;

import com.airlinemanager.player.domain.model.AvatarUrl;
import com.airlinemanager.player.domain.model.DisplayName;
import com.airlinemanager.player.domain.model.Player;
import com.airlinemanager.player.domain.model.PlayerId;
import com.airlinemanager.player.domain.model.Rank;

import java.time.Instant;
import java.util.Optional;

/** Read view of a player returned by queries and commands. */
public record PlayerProfile(PlayerId playerId, DisplayName displayName, Optional<AvatarUrl> avatarUrl,
                            Rank rank, Instant createdAt) {

    public static PlayerProfile of(Player player) {
        return new PlayerProfile(player.id(), player.displayName(), player.avatarUrl(), player.rank(),
                player.createdAt());
    }
}
