package com.airlinemanager.progression.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.progression.domain.model.PlayerId;
import com.airlinemanager.progression.domain.model.Tier;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * {@code progression.RankRecorded} v1: a player's place in the ranking snapshot of {@code gameDay}.
 * {@code previousPosition} is {@code null} when the player was not in the snapshot of the day before.
 */
public record RankRecorded(UUID eventId, Instant occurredAt, PlayerId playerId, LocalDate gameDay, int position,
                           Integer previousPosition, int players, long sevenDayAverage, int stars, Tier tier)
        implements DomainEvent {
}
