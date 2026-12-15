package com.airlinemanager.staff.application.port.in;

import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.ResearchPerks;

import java.time.Instant;
import java.util.UUID;

/**
 * The staff effects of one {@code research.ResearchCompleted} v1 (round 13 brief U-e); a kind the event does not
 * carry is 0. {@code completedAt} is the envelope's {@code occurredAt} when absent or malformed.
 */
public record ResearchPerksFact(UUID eventId, PlayerId playerId, ResearchPerks perks, Instant completedAt) {
}
