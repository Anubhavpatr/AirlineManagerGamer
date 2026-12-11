package com.airlinemanager.homeview.application.port.in;

import com.airlinemanager.homeview.domain.model.PlayerId;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** From {@code player.PlayerProfileUpdated} v1. {@code avatarUrl} null means removed. */
public record PlayerProfileUpdatedFact(UUID eventId, Instant occurredAt, PlayerId playerId,
                                       String displayName, String avatarUrl) {

    public PlayerProfileUpdatedFact {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(occurredAt, "occurredAt");
        Objects.requireNonNull(playerId, "playerId");
    }
}
