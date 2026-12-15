package com.airlinemanager.cargo.application.port.in;

/** Cargo markets follow the Network context's routes. */
public interface ReplicateRoutesUseCase {

    Outcome routeOpened(RouteOpenedFact fact);

    Outcome routeClosed(RouteClosedFact fact);

    /** {@code TOMBSTONE}: closed before it was seen opened. {@code NO_CHANGE}: a repeat, or opened after a tombstone. */
    enum Outcome { OPENED, CLOSED, TOMBSTONE, NO_CHANGE, DUPLICATE_EVENT }
}
