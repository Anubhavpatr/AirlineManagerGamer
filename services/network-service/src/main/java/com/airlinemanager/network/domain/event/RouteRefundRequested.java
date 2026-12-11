package com.airlinemanager.network.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.network.domain.model.Money;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RequestId;
import com.airlinemanager.network.domain.model.RouteId;

import java.time.Instant;
import java.util.UUID;

/**
 * The opening cost was taken after the route had already been cancelled (a late payment): give it
 * back. Sent to the Wallet context as a credit request ({@code wallet.CreditRequested}) under the
 * new {@code refundRequestId} (ADR 0008).
 */
public record RouteRefundRequested(UUID eventId, Instant occurredAt, RouteId routeId, PlayerId playerId,
                                   RequestId refundRequestId, Money amount) implements DomainEvent {
}
