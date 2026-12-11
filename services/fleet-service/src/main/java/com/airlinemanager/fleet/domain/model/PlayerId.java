package com.airlinemanager.fleet.domain.model;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;

import java.util.UUID;

/** The player who owns an aircraft (the airline owner until the Airline aggregate exists, ADR 0002). */
public record PlayerId(UUID value) {

    public static final String INVALID = "fleet.invalid_player_id";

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
