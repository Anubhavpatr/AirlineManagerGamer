package com.airlinemanager.auth.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * A plain-text password as typed by the user. Only lives for the duration of a request: it is
 * hashed via the {@code PasswordHasher} port and never stored, logged or put in an event.
 */
public record Password(String value) {

    public static final int MIN_LENGTH = 8;
    public static final int MAX_LENGTH = 100;
    private static final String CODE = "identity.invalid_password";

    public Password {
        Preconditions.requireNonNull(value, CODE, "Password is required");
        Preconditions.require(value.length() >= MIN_LENGTH && value.length() <= MAX_LENGTH, CODE,
                "Password must be between " + MIN_LENGTH + " and " + MAX_LENGTH + " characters");
    }

    @Override
    public String toString() {
        return "Password[***]";
    }
}
