package com.airlinemanager.auth.adapter.out.messaging;

public final class IdentityTopics {

    /** All events of the UserAccount aggregate, keyed by userId. */
    public static final String USER_EVENTS = "identity.user.events.v1";

    private IdentityTopics() {
    }
}
