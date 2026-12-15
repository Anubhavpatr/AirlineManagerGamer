package com.airlinemanager.research.adapter.out.messaging;

import java.util.List;

/**
 * Payload of {@code research.ResearchCompleted} v1 (frozen, round 8 brief section A). {@code track}:
 * {@code GENERAL}, {@code AIRCRAFT}, (round 11, additive) {@code SERVICES} or (round 13, additive) {@code CARGO}; {@code completedAt}: ISO-8601 UTC.
 * Each effect has {@code kind}, {@code ref} (bankId, modelId or, for {@code SERVICE_UNLOCK},
 * {@code <SERVICE_ID>:PREMIUM|BUDGET}, else null) and {@code value} (totals for discounts, the Lab level and
 * {@code PURCHASE_DISCOUNT_CAP_BP}, points granted for characteristic points, else null). Consumers ignore
 * unknown kinds and track values and apply totals idempotently (largest value, newest {@code completedAt}).
 * ADR 0038. Round 13 (ADR 0045, additive): {@code CARGO_SERVICE_UNLOCK} (ref {@code <CARGO_SERVICE_ID>:PREMIUM|BUDGET},
 * two in one event) and the totals {@code HIRING_DISCOUNT_PERCENT}, {@code TRAINING_DISCOUNT_PERCENT} and
 * {@code MANAGER_COVER_BONUS}.
 */
public record ResearchCompletedPayloadV1(String playerId, String researchId, String track, int level,
                                         String completedAt, List<EffectV1> effects) {

    /** One effect. {@code ref} and {@code value} are null when the kind has none. */
    public record EffectV1(String kind, String ref, Long value) {
    }
}
