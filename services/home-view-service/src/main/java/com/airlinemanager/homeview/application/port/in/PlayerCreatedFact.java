package com.airlinemanager.homeview.application.port.in;

import com.airlinemanager.homeview.domain.model.PlayerId;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** From {@code player.PlayerCreated} v1. {@code avatarUrl} may be null. */
public record PlayerCreatedFact(UUID eventId, Instant occurredAt, PlayerId playerId,
                                String displayName, String avatarUrl, int rank) {

    public PlayerCreatedFact {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(occurredAt, "occurredAt");
        Objects.requireNonNull(playerId, "playerId");
    }
}
