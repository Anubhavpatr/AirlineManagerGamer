package com.airlinemanager.network.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.network.domain.model.AirportRef;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RouteId;

import java.time.Instant;
import java.util.UUID;

/** The route was paid for and is now active. */
public record RouteOpened(UUID eventId, Instant occurredAt, RouteId routeId, PlayerId playerId,
                          AirportRef origin, AirportRef destination, long distanceKm) implements DomainEvent {
}
