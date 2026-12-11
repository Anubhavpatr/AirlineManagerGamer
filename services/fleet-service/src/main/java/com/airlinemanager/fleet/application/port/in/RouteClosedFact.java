package com.airlinemanager.fleet.application.port.in;

import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.RouteId;

import java.util.Objects;
import java.util.UUID;

/** From {@code network.RouteClosed} v1. */
public record RouteClosedFact(UUID eventId, RouteId routeId, PlayerId playerId) {

    public RouteClosedFact {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(routeId, "routeId");
        Objects.requireNonNull(playerId, "playerId");
    }
}
