package com.airlinemanager.progression.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.progression.domain.model.Characteristic;
import com.airlinemanager.progression.domain.model.PlayerId;

import java.time.Instant;
import java.util.UUID;

/** {@code progression.CharacteristicPointsAllocated} v1: {@code total} = allocated to that characteristic now. */
public record CharacteristicPointsAllocated(UUID eventId, Instant occurredAt, PlayerId playerId,
                                            Characteristic characteristic, int points, int total, long unallocated,
                                            Instant allocatedAt) implements DomainEvent {
}
