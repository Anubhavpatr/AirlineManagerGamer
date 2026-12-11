package com.airlinemanager.network.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.network.domain.model.CancelReason;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RouteId;

import java.time.Instant;
import java.util.UUID;

/** The route will not open: the debit was refused, or no answer came in time. */
public record RouteOpeningCancelled(UUID eventId, Instant occurredAt, RouteId routeId, PlayerId playerId,
                                    CancelReason reason) implements DomainEvent {
}
