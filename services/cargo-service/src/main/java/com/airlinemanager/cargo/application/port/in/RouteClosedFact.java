package com.airlinemanager.cargo.application.port.in;

import com.airlinemanager.cargo.domain.model.PlayerId;
import com.airlinemanager.cargo.domain.model.RouteId;

import java.util.UUID;

/** {@code network.RouteClosed} v1. */
public record RouteClosedFact(UUID eventId, RouteId routeId, PlayerId playerId) {
}
