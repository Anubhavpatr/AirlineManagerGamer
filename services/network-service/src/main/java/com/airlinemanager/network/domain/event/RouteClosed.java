package com.airlinemanager.network.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RouteId;

import java.time.Instant;
import java.util.UUID;

/** The player closed an active route. No refund (ADR 0008). */
public record RouteClosed(UUID eventId, Instant occurredAt, RouteId routeId, PlayerId playerId) implements DomainEvent {
}
