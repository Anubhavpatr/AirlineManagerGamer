package com.airlinemanager.wallet.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.wallet.domain.model.Money;
import com.airlinemanager.wallet.domain.model.PlayerId;

import java.time.Instant;
import java.util.UUID;

/**
 * Money was added to a wallet. Domain event only for now: its integration payload is designed
 * with the first use case that credits (phase 5).
 */
public record WalletCredited(UUID eventId, Instant occurredAt, PlayerId playerId, Money amount, Money newBalance)
        implements DomainEvent {
}
