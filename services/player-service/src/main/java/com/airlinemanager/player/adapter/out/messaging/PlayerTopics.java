package com.airlinemanager.player.adapter.out.messaging;

public final class PlayerTopics {

    /** All events of the Player aggregate, keyed by playerId. */
    public static final String PLAYER_EVENTS = "player.player.events.v1";

    private PlayerTopics() {
    }
}
