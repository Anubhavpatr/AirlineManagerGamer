package com.airlinemanager.player.adapter.in.web;

import com.airlinemanager.player.application.port.in.PlayerProfile;
import com.airlinemanager.player.domain.model.AvatarUrl;

import java.time.Instant;

record PlayerResponse(String id, String displayName, String avatarUrl, int rank, Instant createdAt) {

    static PlayerResponse from(PlayerProfile p) {
        return new PlayerResponse(p.playerId().toString(), p.displayName().value(),
                p.avatarUrl().map(AvatarUrl::value).orElse(null), p.rank().value(), p.createdAt());
    }
}
