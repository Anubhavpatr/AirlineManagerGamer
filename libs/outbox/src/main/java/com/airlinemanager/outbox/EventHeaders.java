package com.airlinemanager.outbox;

/** Kafka header names duplicating envelope fields, so consumers can route without parsing. */
public final class EventHeaders {

    public static final String EVENT_ID = "eventId";
    public static final String EVENT_TYPE = "eventType";
    public static final String EVENT_VERSION = "eventVersion";

    private EventHeaders() {
    }
}
