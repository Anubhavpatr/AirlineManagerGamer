package com.airlinemanager.world.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * How many game seconds pass per real second. A game-design setting: a real-time mode would be
 * 1, a fast mode much higher. At most one game day per real second.
 */
public record GameSpeed(int factor) {

    public static final String INVALID = "world.invalid_speed";
    public static final int MAX = 86_400;

    public GameSpeed {
        Preconditions.require(factor >= 1 && factor <= MAX, INVALID,
                "Game speed must be between 1 and " + MAX + ", was " + factor);
    }
}
