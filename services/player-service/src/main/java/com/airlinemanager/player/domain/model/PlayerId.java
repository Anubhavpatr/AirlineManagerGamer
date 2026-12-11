package com.airlinemanager.player.domain.model;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;

import java.util.UUID;

/** Identity of a player. Always equal to the id of the user account the player belongs to. */
public record PlayerId(UUID value) {

    public static final String INVALID = "player.invalid_player_id";

    public PlayerId {
        Preconditions.requireNonNull(value, INVALID, "Player id is required");
    }

    public static PlayerId of(String value) {
        try {
            return new PlayerId(UUID.fromString(value));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new InvariantViolationException(INVALID, "Player id must be a UUID");
        }
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
