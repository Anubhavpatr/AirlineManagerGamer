package com.airlinemanager.player.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.net.URI;
import java.net.URISyntaxException;

/** Absolute https URL of the player's avatar image. */
public record AvatarUrl(String value) {

    public static final int MAX_LENGTH = 500;
    private static final String CODE = "player.invalid_avatar_url";

    public AvatarUrl {
        Preconditions.requireNonBlank(value, CODE, "Avatar URL must not be blank");
        Preconditions.require(value.length() <= MAX_LENGTH, CODE,
                "Avatar URL must be at most " + MAX_LENGTH + " characters");
        Preconditions.require(isHttpsUrl(value), CODE, "Avatar URL must be an absolute https URL");
    }

    private static boolean isHttpsUrl(String value) {
        try {
            URI uri = new URI(value);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null;
        } catch (URISyntaxException e) {
            return false;
        }
    }

    @Override
    public String toString() {
        return value;
    }
}
