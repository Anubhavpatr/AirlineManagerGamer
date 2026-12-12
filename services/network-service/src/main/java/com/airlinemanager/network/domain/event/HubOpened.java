package com.airlinemanager.network.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.network.domain.model.AirportRef;
import com.airlinemanager.network.domain.model.HubId;
import com.airlinemanager.network.domain.model.Money;
import com.airlinemanager.network.domain.model.PlayerId;

import java.time.Instant;
import java.util.UUID;

/** The hub is the player's: free at once (the first hub), or paid for. */
public record HubOpened(UUID eventId, Instant occurredAt, HubId hubId, PlayerId playerId, AirportRef airport,
                        int runwayCategory, boolean free, Money price) implements DomainEvent {
}
