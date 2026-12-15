package com.airlinemanager.cargo.application.port.in;

import com.airlinemanager.cargo.domain.model.CargoUnlock;
import com.airlinemanager.cargo.domain.model.PlayerId;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The cargo unlocks (at least one) of one {@code research.ResearchCompleted} v1. */
public record CargoUnlocksFact(UUID eventId, Instant occurredAt, PlayerId playerId, List<CargoUnlock> unlocks) {
}
