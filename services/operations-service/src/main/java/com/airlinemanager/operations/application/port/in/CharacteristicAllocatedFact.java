package com.airlinemanager.operations.application.port.in;

import com.airlinemanager.operations.domain.model.Characteristic;
import com.airlinemanager.operations.domain.model.PlayerId;

import java.time.Instant;
import java.util.UUID;

/** {@code progression.CharacteristicPointsAllocated} v1 as this context reads it (round 9 brief, B4). */
public record CharacteristicAllocatedFact(UUID eventId, PlayerId playerId, Characteristic characteristic, int total,
                                          Instant allocatedAt) {
}
