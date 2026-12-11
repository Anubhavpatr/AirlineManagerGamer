package com.airlinemanager.fleet.application.port.in;

import com.airlinemanager.fleet.domain.model.Iata;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.RouteId;

import java.util.Objects;
import java.util.UUID;

/** From {@code network.RouteOpened} v1. */
public record RouteOpenedFact(UUID eventId, RouteId routeId, PlayerId playerId, Iata from, Iata to, long distanceKm) {

    public RouteOpenedFact {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(routeId, "routeId");
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
    }
}
