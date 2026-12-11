package com.airlinemanager.network.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.Money;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RequestId;
import com.airlinemanager.network.domain.model.RouteId;

import java.time.Instant;
import java.util.UUID;

/** A player asked to open a route; it waits for payment of {@code cost} under {@code requestId}. */
public record RouteOpeningRequested(UUID eventId, Instant occurredAt, RouteId routeId, PlayerId playerId,
                                    Iata from, Iata to, Money cost, RequestId requestId) implements DomainEvent {
}
