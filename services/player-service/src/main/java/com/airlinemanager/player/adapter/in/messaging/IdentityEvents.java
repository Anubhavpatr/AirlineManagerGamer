package com.airlinemanager.player.adapter.in.messaging;

/**
 * What this service knows about the Identity context's published language. Our own copy:
 * services never import each other's classes.
 */
public final class IdentityEvents {

    public static final String USER_EVENTS_TOPIC = "identity.user.events.v1";
    public static final String USER_REGISTERED = "identity.UserRegistered";

    private IdentityEvents() {
    }
}
