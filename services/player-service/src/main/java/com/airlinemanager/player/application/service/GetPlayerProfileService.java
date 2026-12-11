package com.airlinemanager.player.application.service;

import com.airlinemanager.player.application.port.in.GetPlayerProfileQuery;
import com.airlinemanager.player.application.port.in.PlayerProfile;
import com.airlinemanager.player.application.port.out.PlayerRepository;
import com.airlinemanager.player.domain.exception.PlayerNotFoundException;
import com.airlinemanager.player.domain.model.PlayerId;
import org.springframework.transaction.annotation.Transactional;

public class GetPlayerProfileService implements GetPlayerProfileQuery {

    private final PlayerRepository players;

    public GetPlayerProfileService(PlayerRepository players) {
        this.players = players;
    }

    @Override
    @Transactional(readOnly = true)
    public PlayerProfile getProfile(PlayerId playerId) {
        return players.findById(playerId)
                .map(PlayerProfile::of)
                .orElseThrow(() -> new PlayerNotFoundException(playerId));
    }
}
