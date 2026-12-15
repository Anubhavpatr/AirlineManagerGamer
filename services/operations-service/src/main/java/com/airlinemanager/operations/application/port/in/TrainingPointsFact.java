package com.airlinemanager.operations.application.port.in;

import com.airlinemanager.operations.domain.model.Characteristic;
import com.airlinemanager.operations.domain.model.PlayerId;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * A {@code staff.TrainingPointsChanged} v1 as this context reads it (round 12 brief T-d, T-f): the six points and
 * when they changed ({@code changedAt}, the envelope's {@code occurredAt} when absent or malformed).
 */
public record TrainingPointsFact(UUID eventId, PlayerId playerId, Map<Characteristic, Integer> points,
                                 Instant changedAt) {
}
