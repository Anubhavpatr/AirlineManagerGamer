package com.airlinemanager.homeview.application.port.in;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** From {@code world.GameWorldStarted} v1. */
public record GameWorldStartedFact(UUID eventId, Instant occurredAt, Instant gameEpoch, Instant startedAt,
                                   int speed) {

    public GameWorldStartedFact {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(occurredAt, "occurredAt");
        Objects.requireNonNull(gameEpoch, "gameEpoch");
        Objects.requireNonNull(startedAt, "startedAt");
    }
}
