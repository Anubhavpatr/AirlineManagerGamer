package com.airlinemanager.network.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.network.domain.model.CancelReason;
import com.airlinemanager.network.domain.model.HubId;
import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.PlayerId;

import java.time.Instant;
import java.util.UUID;

/** The hub will not be the player's: the debit was refused, or no answer came in time. */
public record HubPurchaseCancelled(UUID eventId, Instant occurredAt, HubId hubId, PlayerId playerId, Iata iata,
                                   CancelReason reason) implements DomainEvent {
}
