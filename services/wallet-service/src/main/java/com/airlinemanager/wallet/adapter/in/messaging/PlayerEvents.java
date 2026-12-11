package com.airlinemanager.wallet.adapter.in.messaging;

/**
 * What this service knows about the Player context's published language. Our own copy:
 * services never import each other's classes.
 */
public final class PlayerEvents {

    public static final String PLAYER_EVENTS_TOPIC = "player.player.events.v1";
    public static final String PLAYER_CREATED = "player.PlayerCreated";

    private PlayerEvents() {
    }
}
