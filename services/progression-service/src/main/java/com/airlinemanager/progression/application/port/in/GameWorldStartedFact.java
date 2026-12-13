package com.airlinemanager.progression.application.port.in;

import java.time.Instant;
import java.util.UUID;

/** {@code world.GameWorldStarted} v1. */
public record GameWorldStartedFact(UUID eventId, Instant occurredAt, Instant gameEpoch, Instant startedAt, int speed) {
}
