package com.airlinemanager.fleet.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.RouteId;
import com.airlinemanager.fleet.domain.model.UnassignReason;

import java.time.Instant;
import java.util.UUID;

/** The aircraft left its route. */
public record AircraftUnassigned(UUID eventId, Instant occurredAt, AircraftId aircraftId, PlayerId playerId, RouteId routeId, UnassignReason reason)
        implements DomainEvent {
}
