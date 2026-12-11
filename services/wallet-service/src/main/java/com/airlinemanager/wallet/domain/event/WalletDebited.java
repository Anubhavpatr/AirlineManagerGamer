package com.airlinemanager.wallet.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.wallet.domain.model.Money;
import com.airlinemanager.wallet.domain.model.PlayerId;

import java.time.Instant;
import java.util.UUID;

/**
 * Money was taken from a wallet. Domain event only for now: its integration payload is designed
 * with the route-opening saga (phase 5).
 */
public record WalletDebited(UUID eventId, Instant occurredAt, PlayerId playerId, Money amount, Money newBalance)
        implements DomainEvent {
}
