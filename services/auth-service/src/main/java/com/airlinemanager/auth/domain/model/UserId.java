package com.airlinemanager.auth.domain.model;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;

import java.util.UUID;

/** Identity of a user account. The Player context reuses it as {@code playerId}. */
public record UserId(UUID value) {

    public UserId {
        Preconditions.requireNonNull(value, "identity.invalid_user_id", "User id is required");
    }

    public static UserId of(String value) {
        try {
            return new UserId(UUID.fromString(value));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new InvariantViolationException(
                    "identity.invalid_user_id", "User id must be a UUID");
        }
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
