package com.airlinemanager.fleet.application.port.in;

import com.airlinemanager.fleet.domain.model.PlayerId;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The part of {@code research.ResearchCompleted} v1 fleet needs: the {@code ref} of every
 * {@code AIRCRAFT_UNLOCK} effect, as sent (they may name models this catalogue does not know), and the
 * largest valid {@code PURCHASE_DISCOUNT_CAP_BP} value (round 11, ADR 0039), or {@code null} without one.
 */
public record ResearchCompletedFact(UUID eventId, Instant occurredAt, PlayerId playerId, String researchId,
                                    List<String> unlockedModelRefs, Integer discountCapBp) {

    public ResearchCompletedFact {
        unlockedModelRefs = List.copyOf(unlockedModelRefs);
    }

    /** An event with aircraft unlocks only. */
    public ResearchCompletedFact(UUID eventId, Instant occurredAt, PlayerId playerId, String researchId,
                                 List<String> unlockedModelRefs) {
        this(eventId, occurredAt, playerId, researchId, unlockedModelRefs, null);
    }
}
