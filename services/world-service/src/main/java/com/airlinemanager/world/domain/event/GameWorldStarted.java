package com.airlinemanager.world.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.world.domain.model.GameSpeed;
import com.airlinemanager.world.domain.model.GameWorldId;

import java.time.Instant;
import java.util.UUID;

/** The game clock started: at real instant {@code startedAt} it showed {@code gameEpoch}. */
public record GameWorldStarted(UUID eventId, Instant occurredAt, GameWorldId worldId, Instant gameEpoch,
                               Instant startedAt, GameSpeed speed) implements DomainEvent {
}
