package com.airlinemanager.network.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.network.domain.model.AirportRef;
import com.airlinemanager.network.domain.model.HubId;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RouteId;
import com.airlinemanager.network.domain.model.RouteMarketSizes;

import java.time.Instant;
import java.util.UUID;

/**
 * The route was paid for and is now active. {@code hubId} is {@code null} for a route requested
 * before routes started at hubs (ADR 0015). {@code marketSizes} (ADR 0023) are the airports' sizes
 * stored when the route was requested; unknown sizes are {@code null} (never the record itself).
 */
public record RouteOpened(UUID eventId, Instant occurredAt, RouteId routeId, PlayerId playerId, HubId hubId,
                          AirportRef origin, AirportRef destination, long distanceKm,
                          RouteMarketSizes marketSizes) implements DomainEvent {

    public RouteOpened {
        marketSizes = marketSizes == null ? RouteMarketSizes.UNKNOWN : marketSizes;
    }
}
