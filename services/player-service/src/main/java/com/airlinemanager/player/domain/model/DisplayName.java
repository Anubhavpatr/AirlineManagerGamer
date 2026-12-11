package com.airlinemanager.player.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * Name shown on the Home screen. 3 to 50 characters, no leading or trailing whitespace: wide
 * enough that every valid username is a valid initial display name.
 */
public record DisplayName(String value) {

    public static final int MIN_LENGTH = 3;
    public static final int MAX_LENGTH = 50;
    private static final String CODE = "player.invalid_display_name";

    public DisplayName {
        Preconditions.requireNonBlank(value, CODE, "Display name is required");
        Preconditions.require(value.equals(value.strip()), CODE,
                "Display name must not start or end with whitespace");
        Preconditions.require(value.length() >= MIN_LENGTH && value.length() <= MAX_LENGTH, CODE,
                "Display name must be between " + MIN_LENGTH + " and " + MAX_LENGTH + " characters");
    }

    @Override
    public String toString() {
        return value;
    }
}
