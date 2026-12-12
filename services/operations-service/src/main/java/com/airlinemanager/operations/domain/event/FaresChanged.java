package com.airlinemanager.operations.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.operations.domain.model.Fares;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RouteId;

import java.time.LocalDate;
import java.time.Instant;
import java.util.UUID;

/** The player set new fares on a route; they apply from {@code effectiveFromGameDay}. Published as {@code operations.FaresChanged}. */
public record FaresChanged(UUID eventId, Instant occurredAt, RouteId routeId, PlayerId playerId, Fares fares, LocalDate effectiveFromGameDay) implements DomainEvent {
}
