package com.airlinemanager.homeview.application.port.out;

import java.util.UUID;

/** The consumer inbox of this service. Must take part in the caller's transaction. */
public interface ProcessedEvents {

    /**
     * Records that this service handled {@code eventId}.
     *
     * @return {@code true} on the first delivery; {@code false} if the event was already processed
     *         and must be skipped
     */
    boolean markProcessed(UUID eventId);
}
