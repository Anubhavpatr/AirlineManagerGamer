package com.airlinemanager.progression.application.port.in;

import com.airlinemanager.progression.domain.model.PlayerId;

import java.util.UUID;

/**
 * {@code research.ResearchCompleted} v1 reduced to its characteristic points: the sum of the values of its
 * {@code CHARACTERISTIC_POINTS} effects ({@code 0} when it has none).
 */
public record ResearchGrantFact(UUID eventId, PlayerId playerId, String researchId, long points) {
}
