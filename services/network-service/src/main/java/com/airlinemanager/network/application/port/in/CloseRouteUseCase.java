package com.airlinemanager.network.application.port.in;

import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RouteId;

/**
 * Closes one of the player's active routes. No refund (ADR 0008).
 *
 * @throws com.airlinemanager.network.domain.exception.RouteNotFoundException  unknown, or another player's route
 * @throws com.airlinemanager.network.domain.exception.RouteNotActiveException the route is not {@code ACTIVE}
 */
public interface CloseRouteUseCase {

    void close(PlayerId playerId, RouteId routeId);
}
