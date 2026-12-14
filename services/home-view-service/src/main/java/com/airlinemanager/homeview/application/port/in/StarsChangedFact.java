package com.airlinemanager.homeview.application.port.in;

import com.airlinemanager.homeview.domain.model.PlayerId;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** From {@code progression.StarsChanged} v1 ({@code previousStars} is not shown on Home). */
public record StarsChangedFact(UUID eventId, Instant occurredAt, PlayerId playerId, LocalDate gameDay, int stars,
                               String tier, long sevenDayAverage) {
}
