package com.airlinemanager.fleet.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.AircraftModelId;
import com.airlinemanager.fleet.domain.model.Money;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.Registration;
import com.airlinemanager.fleet.domain.model.RequestId;

import java.time.Instant;
import java.util.UUID;

/** The player sold the aircraft to the market for {@code value}, credited under {@code requestId} (ADR 0020). */
public record AircraftSold(UUID eventId, Instant occurredAt, AircraftId aircraftId, PlayerId playerId,
                           AircraftModelId modelId, Registration registration, Money value, RequestId requestId)
        implements DomainEvent {
}
