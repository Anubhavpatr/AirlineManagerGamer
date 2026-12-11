package com.airlinemanager.network.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.network.domain.model.Money;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RequestId;
import com.airlinemanager.network.domain.model.RouteId;

import java.time.Instant;
import java.util.UUID;

/**
 * The route's opening cost must be taken from the player's wallet. Sent to the Wallet context as
 * a debit request ({@code wallet.DebitRequested}); the answer carries {@code requestId}.
 */
public record RoutePaymentRequested(UUID eventId, Instant occurredAt, RouteId routeId, PlayerId playerId,
                                    RequestId requestId, Money amount) implements DomainEvent {
}
