package com.airlinemanager.operations.application.port.in;

import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.ServiceUnlock;

import java.util.List;
import java.util.UUID;

/** The {@code SERVICE_UNLOCK} effects of one {@code research.ResearchCompleted} v1 (known services and sides only). */
public record ServiceUnlockFact(UUID eventId, PlayerId playerId, List<ServiceUnlock> unlocks) {

    public ServiceUnlockFact {
        unlocks = List.copyOf(unlocks);
    }
}
