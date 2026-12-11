package com.airlinemanager.homeview.application.port.in;

import com.airlinemanager.homeview.domain.model.PlayerId;
import com.airlinemanager.homeview.domain.model.RouteId;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** From {@code network.RouteClosed} v1. */
public record RouteClosedFact(UUID eventId, Instant occurredAt, RouteId routeId, PlayerId playerId) {

    public RouteClosedFact {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(occurredAt, "occurredAt");
        Objects.requireNonNull(routeId, "routeId");
        Objects.requireNonNull(playerId, "playerId");
    }
}
