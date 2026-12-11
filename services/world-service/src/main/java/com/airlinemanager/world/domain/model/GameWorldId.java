package com.airlinemanager.world.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/** Identity of the game world. There is exactly one world today: {@link #MAIN}. */
public record GameWorldId(String value) {

    public static final String INVALID = "world.invalid_world_id";
    public static final GameWorldId MAIN = new GameWorldId("main");

    public GameWorldId {
        Preconditions.requireNonBlank(value, INVALID, "Game world id is required");
    }

    @Override
    public String toString() {
        return value;
    }
}
