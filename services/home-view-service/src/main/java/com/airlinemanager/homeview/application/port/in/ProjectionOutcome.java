package com.airlinemanager.homeview.application.port.in;

/** What a projection use case did with one event. */
public enum ProjectionOutcome {
    APPLIED,
    /** Applied, but a counter would have left its valid range and was clamped (fleet counters, ADR 0012). */
    CLAMPED,
    /** This event id was already processed: nothing done. */
    DUPLICATE_EVENT,
    /** An event of the same source that occurred later was already applied, or the route is closed: ignored. */
    STALE_EVENT
}
