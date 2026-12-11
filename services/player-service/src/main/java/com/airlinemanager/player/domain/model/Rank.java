package com.airlinemanager.player.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/** Player level, displayed as stars. Every player starts at {@link #INITIAL}. */
public record Rank(int value) {

    public static final Rank INITIAL = new Rank(1);

    public Rank {
        Preconditions.require(value >= 1, "player.invalid_rank", "Rank must be at least 1");
    }
}
