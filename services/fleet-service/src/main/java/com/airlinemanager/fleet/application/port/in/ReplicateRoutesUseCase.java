package com.airlinemanager.fleet.application.port.in;

/** Keeps Fleet's route replica up to date from network events. Idempotent (inbox and row state). */
public interface ReplicateRoutesUseCase {

    Outcome routeOpened(RouteOpenedFact fact);

    /** Marks the route closed. The aircraft on it are unassigned afterwards by {@link UnassignAircraftFromClosedRouteUseCase}. */
    Outcome routeClosed(RouteClosedFact fact);

    enum Outcome {
        APPLIED,
        /** Already known in that state (or a late {@code RouteOpened} of a closed route). */
        NO_CHANGE,
        DUPLICATE_EVENT
    }
}
