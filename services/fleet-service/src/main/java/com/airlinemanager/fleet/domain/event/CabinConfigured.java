package com.airlinemanager.fleet.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.CabinLayout;
import com.airlinemanager.fleet.domain.model.PlayerId;

import java.time.Instant;
import java.util.UUID;

/** The cabin was reconfigured. Internal: not published in 6a. */
public record CabinConfigured(UUID eventId, Instant occurredAt, AircraftId aircraftId, PlayerId playerId, CabinLayout cabin)
        implements DomainEvent {
}
