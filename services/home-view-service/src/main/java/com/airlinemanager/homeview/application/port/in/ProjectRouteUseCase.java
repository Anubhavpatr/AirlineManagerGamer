package com.airlinemanager.homeview.application.port.in;

/** Projects Network context route events into the Home screen's routes. Idempotent and order-tolerant. */
public interface ProjectRouteUseCase {

    /** Shows the route, unless it was closed or a later event of it was already applied. */
    ProjectionOutcome routeOpened(RouteOpenedFact fact);

    /** Removes the route and remembers that it is closed, unless a later event was already applied. */
    ProjectionOutcome routeClosed(RouteClosedFact fact);
}
