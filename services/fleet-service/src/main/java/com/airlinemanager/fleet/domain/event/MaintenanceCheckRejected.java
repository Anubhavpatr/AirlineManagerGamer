package com.airlinemanager.fleet.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.CancelReason;
import com.airlinemanager.fleet.domain.model.CheckType;
import com.airlinemanager.fleet.domain.model.PlayerId;

import java.time.Instant;
import java.util.UUID;

/** A check was not paid (refused or timed out). Internal: not published in 6a. */
public record MaintenanceCheckRejected(UUID eventId, Instant occurredAt, AircraftId aircraftId, PlayerId playerId, CheckType check, CancelReason reason)
        implements DomainEvent {
}
