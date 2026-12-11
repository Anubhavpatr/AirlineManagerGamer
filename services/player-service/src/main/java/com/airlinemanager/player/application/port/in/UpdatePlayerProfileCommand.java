package com.airlinemanager.player.application.port.in;

import com.airlinemanager.player.domain.model.AvatarUrl;
import com.airlinemanager.player.domain.model.DisplayName;
import com.airlinemanager.player.domain.model.PlayerId;

import java.util.Objects;

/** @param avatarUrl null removes the avatar */
public record UpdatePlayerProfileCommand(PlayerId playerId, DisplayName displayName, AvatarUrl avatarUrl) {

    public UpdatePlayerProfileCommand {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(displayName, "displayName");
    }
}
