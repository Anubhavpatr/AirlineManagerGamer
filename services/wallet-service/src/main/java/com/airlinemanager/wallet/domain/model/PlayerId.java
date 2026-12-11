package com.airlinemanager.wallet.domain.model;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;

import java.util.UUID;

/** Identity of the player who owns a wallet. The wallet has the same id (one wallet per player). */
public record PlayerId(UUID value) {

    public static final String INVALID = "wallet.invalid_player_id";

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
