package com.airlinemanager.wallet.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.wallet.domain.model.Currency;
import com.airlinemanager.wallet.domain.model.Money;
import com.airlinemanager.wallet.domain.model.PlayerId;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** A player's wallet was opened with these balances (every currency). */
public record WalletOpened(UUID eventId, Instant occurredAt, PlayerId playerId, Map<Currency, Money> balances)
        implements DomainEvent {

    public WalletOpened {
        balances = Map.copyOf(balances);
    }
}
