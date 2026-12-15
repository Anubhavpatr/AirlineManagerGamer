package com.airlinemanager.operations.application.port.in;

import com.airlinemanager.operations.domain.model.PlayerId;

import java.time.Instant;
import java.util.UUID;

/**
 * A {@code cargo.CargoServicesChanged} v1 as this context reads it (round 13 brief U-d): the passenger demand penalty
 * in basis points and when it changed ({@code changedAt}, the envelope's {@code occurredAt} when absent or malformed).
 */
public record DemandPenaltyFact(UUID eventId, PlayerId playerId, int penaltyBp, Instant changedAt) {
}
