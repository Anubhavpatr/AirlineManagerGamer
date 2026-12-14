package com.airlinemanager.progression.application.port.in;

import com.airlinemanager.progression.domain.model.PlayerId;

import java.time.Instant;
import java.util.UUID;

/** {@code player.PlayerCreated} or {@code player.PlayerProfileUpdated} v1: the display name. */
public record PlayerNameFact(UUID eventId, Instant occurredAt, PlayerId playerId, String displayName) {
}
