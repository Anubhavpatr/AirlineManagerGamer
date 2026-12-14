package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Instant;

/**
 * A replicated {@code SERVICE_UNLOCK} effect of {@code research.ResearchCompleted} (round 11 brief S-c): the player
 * may choose the {@code side}'s ±2 setting of {@code serviceId}. Unlocks are never taken back.
 */
public record ServiceUnlock(PlayerId playerId, ServiceId serviceId, ServiceSide side, String researchId,
                            Instant completedAt) {

    public static final String INVALID = "operations.invalid_service_unlock";

    public ServiceUnlock {
        Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        Preconditions.requireNonNull(serviceId, INVALID, "serviceId is required");
        Preconditions.requireNonNull(side, INVALID, "side is required");
        Preconditions.requireNonBlank(researchId, INVALID, "researchId is required");
        Preconditions.requireNonNull(completedAt, INVALID, "completedAt is required");
    }
}
