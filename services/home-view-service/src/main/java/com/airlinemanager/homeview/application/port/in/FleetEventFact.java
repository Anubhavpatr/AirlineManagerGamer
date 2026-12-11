package com.airlinemanager.homeview.application.port.in;

import com.airlinemanager.homeview.domain.model.PlayerId;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * From {@code fleet.AircraftDelivered}, {@code fleet.AircraftAssigned} or
 * {@code fleet.AircraftUnassigned} v1: the Home counters need only whose fleet changed and when.
 */
public record FleetEventFact(UUID eventId, Instant occurredAt, PlayerId playerId, UUID aircraftId) {

    public FleetEventFact {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(occurredAt, "occurredAt");
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(aircraftId, "aircraftId");
    }
}
