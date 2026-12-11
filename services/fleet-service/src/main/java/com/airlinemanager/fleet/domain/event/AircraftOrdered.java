package com.airlinemanager.fleet.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.AircraftModelId;
import com.airlinemanager.fleet.domain.model.Money;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.RequestId;

import java.time.Instant;
import java.util.UUID;

/** A player ordered an aircraft; it waits for payment of {@code price} under {@code requestId}. */
public record AircraftOrdered(UUID eventId, Instant occurredAt, AircraftId aircraftId, PlayerId playerId, AircraftModelId modelId, Money price, RequestId requestId)
        implements DomainEvent {
}
