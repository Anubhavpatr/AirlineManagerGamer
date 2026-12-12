package com.airlinemanager.banking.application.port.in;

import com.airlinemanager.banking.domain.model.PlayerId;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Our reading of {@code research.ResearchCompleted} v1: the effects as sent, unknown kinds included (the
 * use case applies what it knows and ignores the rest).
 */
public record ResearchCompletedFact(UUID eventId, Instant occurredAt, PlayerId playerId, String researchId,
                                    List<Effect> effects) {

    public ResearchCompletedFact {
        effects = effects == null ? List.of() : effects.stream().filter(java.util.Objects::nonNull).toList();
    }

    /** One effect: {@code ref} and {@code value} may be absent. */
    public record Effect(String kind, String ref, Long value) {
    }
}
