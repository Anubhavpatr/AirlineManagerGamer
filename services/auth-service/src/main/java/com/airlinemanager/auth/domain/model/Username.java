package com.airlinemanager.auth.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/** Login name of a user account: 3 to 50 characters, no leading or trailing whitespace. */
public record Username(String value) {

    public static final int MIN_LENGTH = 3;
    public static final int MAX_LENGTH = 50;
    private static final String CODE = "identity.invalid_username";

    public Username {
        Preconditions.requireNonBlank(value, CODE, "Username is required");
        Preconditions.require(value.equals(value.strip()), CODE,
                "Username must not start or end with whitespace");
        Preconditions.require(value.length() >= MIN_LENGTH && value.length() <= MAX_LENGTH, CODE,
                "Username must be between " + MIN_LENGTH + " and " + MAX_LENGTH + " characters");
    }

    @Override
    public String toString() {
        return value;
    }
}
