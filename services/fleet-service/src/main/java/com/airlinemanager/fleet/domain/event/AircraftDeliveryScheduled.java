package com.airlinemanager.fleet.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.AircraftModelId;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.Registration;

import java.time.Instant;
import java.util.UUID;

/** The purchase was paid; the aircraft travels to the player and arrives at {@code deliveryDueAt} (ADR 0020). */
public record AircraftDeliveryScheduled(UUID eventId, Instant occurredAt, AircraftId aircraftId, PlayerId playerId,
                                        AircraftModelId modelId, Registration registration, Instant deliveryDueAt)
        implements DomainEvent {
}
