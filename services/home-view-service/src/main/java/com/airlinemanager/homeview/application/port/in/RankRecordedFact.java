package com.airlinemanager.homeview.application.port.in;

import com.airlinemanager.homeview.domain.model.PlayerId;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** From {@code progression.RankRecorded} v1 ({@code previousPosition} is not shown on Home). */
public record RankRecordedFact(UUID eventId, Instant occurredAt, PlayerId playerId, LocalDate gameDay, int position,
                               int players, long sevenDayAverage, int stars, String tier) {
}
