package com.airlinemanager.network.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.network.domain.model.HubId;
import com.airlinemanager.network.domain.model.Money;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RequestId;

import java.time.Instant;
import java.util.UUID;

/** The hub's price must be taken from the wallet: {@code wallet.DebitRequested}, reason {@code hub.purchase}. */
public record HubPaymentRequested(UUID eventId, Instant occurredAt, HubId hubId, PlayerId playerId,
                                  RequestId requestId, Money amount) implements DomainEvent {
}
