package com.airlinemanager.homeview.application.port.in;

import com.airlinemanager.homeview.domain.model.PlayerId;
import com.airlinemanager.homeview.domain.model.WalletSection;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** From {@code wallet.WalletOpened} v1. */
public record WalletOpenedFact(UUID eventId, Instant occurredAt, PlayerId playerId, WalletSection balances) {

    public WalletOpenedFact {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(occurredAt, "occurredAt");
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(balances, "balances");
    }
}
