package com.airlinemanager.research.adapter.out.messaging;

import java.util.List;

/**
 * Payload of {@code research.ResearchCompleted} v1 (frozen, round 8 brief section A). {@code track}:
 * {@code GENERAL} or {@code AIRCRAFT}; {@code completedAt}: ISO-8601 UTC. Each effect has {@code kind},
 * {@code ref} (bankId or modelId, else null) and {@code value} (totals for discounts and the Lab level,
 * points granted for characteristic points, else null). Consumers ignore unknown kinds and apply totals
 * idempotently (largest value, newest {@code completedAt}).
 */
public record ResearchCompletedPayloadV1(String playerId, String researchId, String track, int level,
                                         String completedAt, List<EffectV1> effects) {

    /** One effect. {@code ref} and {@code value} are null when the kind has none. */
    public record EffectV1(String kind, String ref, Long value) {
    }
}
