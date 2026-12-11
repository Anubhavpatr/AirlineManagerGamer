package com.airlinemanager.homeview.application.port.in;

import com.airlinemanager.homeview.domain.model.HomeRoute;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** From {@code network.RouteOpened} v1 ({@code distanceKm} is not shown on Home and not kept). */
public record RouteOpenedFact(UUID eventId, Instant occurredAt, HomeRoute route) {

    public RouteOpenedFact {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(occurredAt, "occurredAt");
        Objects.requireNonNull(route, "route");
    }
}
