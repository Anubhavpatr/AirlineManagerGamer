package com.airlinemanager.network.application.port.in;

import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RouteId;

import java.util.List;

/** A player's own routes. Another player's route is "not found". */
public interface GetRoutesQuery {

    /** Every route of the player, every status, newest first. */
    List<RouteView> listRoutes(PlayerId playerId);

    /** @throws com.airlinemanager.network.domain.exception.RouteNotFoundException unknown, or not the player's */
    RouteView getRoute(PlayerId playerId, RouteId routeId);
}
