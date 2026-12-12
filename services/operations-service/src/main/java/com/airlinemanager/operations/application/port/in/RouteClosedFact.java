package com.airlinemanager.operations.application.port.in;

import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RouteId;

import java.time.Instant;
import java.util.UUID;

/** {@code network.RouteClosed} v1. */
public record RouteClosedFact(UUID eventId, Instant occurredAt, RouteId routeId, PlayerId playerId) {
}
