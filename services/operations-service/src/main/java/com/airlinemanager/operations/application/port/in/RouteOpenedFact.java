package com.airlinemanager.operations.application.port.in;

import com.airlinemanager.operations.domain.model.HubId;
import com.airlinemanager.operations.domain.model.Iata;
import com.airlinemanager.operations.domain.model.MarketSize;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RouteId;

import java.time.Instant;
import java.util.UUID;

/** {@code network.RouteOpened} v1 as this context reads it. {@code hubId} may be null; missing sizes are already 5. */
public record RouteOpenedFact(UUID eventId, Instant occurredAt, RouteId routeId, PlayerId playerId, HubId hubId,
                              Iata from, Iata to, long distanceKm, MarketSize fromSize, MarketSize toSize) {
}
