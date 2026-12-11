package com.airlinemanager.homeview.application.port.in;

import com.airlinemanager.homeview.domain.model.PlayerId;
import com.airlinemanager.homeview.domain.model.WalletSection;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * From {@code wallet.WalletCredited} v1 or {@code wallet.WalletDebited} v1: every balance after the
 * change, so the projection replaces its copy and needs no arithmetic.
 */
public record WalletBalancesChangedFact(UUID eventId, Instant occurredAt, PlayerId playerId, WalletSection balances) {

    public WalletBalancesChangedFact {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(occurredAt, "occurredAt");
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(balances, "balances");
    }
}
