package com.airlinemanager.cargo.domain.event;

import com.airlinemanager.cargo.domain.model.PlayerId;
import com.airlinemanager.domaincore.DomainEvent;

import java.time.Instant;
import java.util.UUID;

/** From the game day after {@code changedAt} the player's cargo services cost {@code passengerDemandPenaltyBp}. */
public record CargoServicesChanged(UUID eventId, Instant occurredAt, PlayerId playerId, int passengerDemandPenaltyBp,
                                   Instant changedAt) implements DomainEvent {
}
