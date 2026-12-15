package com.airlinemanager.cargo.application.port.in;

import com.airlinemanager.cargo.domain.model.AircraftId;

import java.time.Instant;
import java.util.UUID;

/** {@code fleet.AircraftUnassigned} v1, of any aircraft: the event does not say whether it was a freighter. */
public record AircraftUnassignedFact(UUID eventId, Instant occurredAt, AircraftId aircraftId) {
}
