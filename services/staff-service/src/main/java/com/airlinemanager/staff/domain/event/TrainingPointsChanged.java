package com.airlinemanager.staff.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.TrainingPoints;

import java.time.Instant;
import java.util.UUID;

/**
 * {@code staff.TrainingPointsChanged} v1 (round 12 brief T-d): the player's training points {@code T[c]} changed
 * (a training paid, a retirement). {@code changedAt} is the real instant of the change (= {@code occurredAt}).
 */
public record TrainingPointsChanged(UUID eventId, Instant occurredAt, PlayerId playerId, TrainingPoints points,
                                    Instant changedAt) implements DomainEvent {
}
