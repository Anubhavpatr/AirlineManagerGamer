package com.airlinemanager.operations.application.port.in;

import com.airlinemanager.operations.domain.model.AircraftId;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RouteId;

import java.time.Instant;
import java.util.UUID;

/** {@code fleet.AircraftUnassigned} v1. */
public record AircraftUnassignedFact(UUID eventId, Instant occurredAt, AircraftId aircraftId, PlayerId playerId,
                                     RouteId routeId) {
}
