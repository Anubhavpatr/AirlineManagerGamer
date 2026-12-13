package com.airlinemanager.progression.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.progression.domain.model.PlayerId;
import com.airlinemanager.progression.domain.model.Tier;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * {@code progression.StarsChanged} v1: the first recorded day of a player, or a change of star level.
 * {@code previousStars} is {@code null} on the first day; {@code gameDay} is the newest recorded day.
 */
public record StarsChanged(UUID eventId, Instant occurredAt, PlayerId playerId, LocalDate gameDay, int stars,
                           Integer previousStars, Tier tier, long sevenDayAverage) implements DomainEvent {
}
