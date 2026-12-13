package com.airlinemanager.fleet.application.port.in;

import com.airlinemanager.fleet.domain.model.PlayerId;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The part of {@code research.ResearchCompleted} v1 fleet needs: the {@code ref} of every
 * {@code AIRCRAFT_UNLOCK} effect, as sent (they may name models this catalogue does not know).
 */
public record ResearchCompletedFact(UUID eventId, Instant occurredAt, PlayerId playerId, String researchId,
                                    List<String> unlockedModelRefs) {

    public ResearchCompletedFact {
        unlockedModelRefs = List.copyOf(unlockedModelRefs);
    }
}
