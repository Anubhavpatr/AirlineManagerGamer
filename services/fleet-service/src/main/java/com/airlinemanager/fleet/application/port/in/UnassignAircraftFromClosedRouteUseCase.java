package com.airlinemanager.fleet.application.port.in;

import com.airlinemanager.fleet.domain.model.RouteId;

/**
 * Unassigns every aircraft still flying a closed route (reason {@code route_closed}), one aircraft
 * per transaction. Safe to repeat: aircraft already unassigned are skipped.
 */
public interface UnassignAircraftFromClosedRouteUseCase {

    /** @return how many aircraft were unassigned */
    int unassignAll(RouteId closedRoute);
}
