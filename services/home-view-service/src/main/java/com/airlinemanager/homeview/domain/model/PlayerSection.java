package com.airlinemanager.homeview.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * The Player context's facts as the Home screen shows them. {@code avatarUrl} may be null;
 * {@code rank} is null only if a profile update was projected before any PlayerCreated.
 */
public record PlayerSection(String displayName, String avatarUrl, Integer rank) {

    public PlayerSection {
        Preconditions.requireNonBlank(displayName, "home.invalid_player_section", "Display name is required");
    }
}
