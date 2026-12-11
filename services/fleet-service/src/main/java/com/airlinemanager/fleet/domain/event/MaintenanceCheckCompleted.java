package com.airlinemanager.fleet.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.CheckType;
import com.airlinemanager.fleet.domain.model.PlayerId;

import java.time.Instant;
import java.util.UUID;

/** A check was paid and done: wear reset (Check D also resets the age). */
public record MaintenanceCheckCompleted(UUID eventId, Instant occurredAt, AircraftId aircraftId, PlayerId playerId, CheckType check)
        implements DomainEvent {
}
