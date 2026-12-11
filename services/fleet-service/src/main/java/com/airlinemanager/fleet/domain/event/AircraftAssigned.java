package com.airlinemanager.fleet.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.RouteId;

import java.time.Instant;
import java.util.UUID;

/** The aircraft now flies {@code weeklyRotations} round trips a week on the route. */
public record AircraftAssigned(UUID eventId, Instant occurredAt, AircraftId aircraftId, PlayerId playerId, RouteId routeId, int weeklyRotations)
        implements DomainEvent {
}
