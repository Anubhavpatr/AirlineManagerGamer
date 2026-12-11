package com.airlinemanager.wallet.application.port.in;

import com.airlinemanager.wallet.domain.model.PlayerId;

import java.util.Objects;
import java.util.UUID;

/**
 * Built from a {@code player.PlayerCreated} event.
 *
 * @param eventId id of the triggering event, used to drop duplicate deliveries
 */
public record OpenWalletForPlayerCommand(UUID eventId, PlayerId playerId) {

    public OpenWalletForPlayerCommand {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(playerId, "playerId");
    }
}
