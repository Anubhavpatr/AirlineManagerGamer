package com.airlinemanager.network.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.network.domain.model.HubId;
import com.airlinemanager.network.domain.model.Money;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RequestId;

import java.time.Instant;
import java.util.UUID;

/**
 * The hub's price was taken after the purchase had been cancelled: give it back with
 * {@code wallet.CreditRequested}, reason {@code hub.refund}, under the new {@code refundRequestId}.
 */
public record HubRefundRequested(UUID eventId, Instant occurredAt, HubId hubId, PlayerId playerId,
                                 RequestId refundRequestId, Money amount) implements DomainEvent {
}
