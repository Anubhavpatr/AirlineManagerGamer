package com.airlinemanager.fleet.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.AircraftModelId;
import com.airlinemanager.fleet.domain.model.CabinLayout;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.Registration;

import java.time.Instant;
import java.util.UUID;

/** The purchase was paid; the aircraft is in service (delivery is instant in 6a). */
public record AircraftDelivered(UUID eventId, Instant occurredAt, AircraftId aircraftId, PlayerId playerId, AircraftModelId modelId, String modelName, Registration registration, CabinLayout cabin)
        implements DomainEvent {
}
