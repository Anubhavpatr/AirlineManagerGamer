package com.airlinemanager.fleet.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.CancelReason;
import com.airlinemanager.fleet.domain.model.PlayerId;

import java.time.Instant;
import java.util.UUID;

/** The purchase will not happen: the debit was refused or never answered. */
public record AircraftOrderCancelled(UUID eventId, Instant occurredAt, AircraftId aircraftId, PlayerId playerId, CancelReason reason)
        implements DomainEvent {
}
