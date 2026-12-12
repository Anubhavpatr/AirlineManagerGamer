package com.airlinemanager.research.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.ResearchId;

import java.time.Instant;
import java.util.UUID;

/** A research was paid (or is free) and runs until {@code completesAt} (real time). Informational. */
public record ResearchStarted(UUID eventId, Instant occurredAt, PlayerId playerId, ResearchId researchId,
                              Instant startedAt, Instant completesAt) implements DomainEvent {
}
