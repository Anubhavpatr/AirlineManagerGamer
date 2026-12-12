package com.airlinemanager.research.application.port.in;

import com.airlinemanager.research.domain.model.PlayerId;

import java.time.Instant;
import java.util.UUID;

/** {@code player.PlayerCreated} v1: only what opens a research profile. */
public record PlayerCreatedFact(UUID eventId, Instant occurredAt, PlayerId playerId) {
}
