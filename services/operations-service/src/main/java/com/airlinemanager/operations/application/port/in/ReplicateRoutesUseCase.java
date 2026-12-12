package com.airlinemanager.operations.application.port.in;

/** Keeps a {@code RouteMarket} per route from {@code network.route.events.v1}. Idempotent (inbox and state). */
public interface ReplicateRoutesUseCase {

    Outcome routeOpened(RouteOpenedFact fact);

    Outcome routeClosed(RouteClosedFact fact);

    enum Outcome {
        /** A market was opened (and the player's settlement cursor created if it was the first). */
        OPENED,
        /** The market was closed. */
        CLOSED,
        /** Closed before it was seen opened: tombstone stored. */
        TOMBSTONE,
        /** Already known (a repeat, or an open after the close): nothing changed. */
        NO_CHANGE,
        /** This message id was already processed. */
        DUPLICATE_EVENT
    }
}
