package com.airlinemanager.operations.application.port.in;

import com.airlinemanager.operations.domain.model.PlayerId;

import java.time.Instant;
import java.util.UUID;

/**
 * The part of {@code research.ResearchCompleted} v1 operations needs: the new audit and simulation discount
 * totals ({@code null} when the event has no such effect) and when the research completed.
 */
public record StudyDiscountFact(UUID eventId, PlayerId playerId, Instant completedAt, Long auditPercent,
                                Long simulationPercent) {
}
