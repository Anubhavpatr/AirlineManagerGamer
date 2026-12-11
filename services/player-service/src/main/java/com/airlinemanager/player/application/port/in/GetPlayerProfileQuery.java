package com.airlinemanager.player.application.port.in;

import com.airlinemanager.player.domain.model.PlayerId;

public interface GetPlayerProfileQuery {

    /** @throws com.airlinemanager.player.domain.exception.PlayerNotFoundException */
    PlayerProfile getProfile(PlayerId playerId);
}
