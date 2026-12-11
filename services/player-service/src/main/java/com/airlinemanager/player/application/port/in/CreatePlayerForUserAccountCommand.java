package com.airlinemanager.player.application.port.in;

import com.airlinemanager.player.domain.model.DisplayName;
import com.airlinemanager.player.domain.model.PlayerId;

import java.util.Objects;
import java.util.UUID;

/**
 * Built from an {@code identity.UserRegistered} event.
 *
 * @param eventId            id of the triggering event, used to drop duplicate deliveries
 * @param playerId           the user account's id
 * @param initialDisplayName the user account's username
 */
public record CreatePlayerForUserAccountCommand(UUID eventId, PlayerId playerId, DisplayName initialDisplayName) {

    public CreatePlayerForUserAccountCommand {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(initialDisplayName, "initialDisplayName");
    }
}
