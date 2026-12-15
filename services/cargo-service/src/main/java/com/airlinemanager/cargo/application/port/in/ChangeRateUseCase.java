package com.airlinemanager.cargo.application.port.in;

import com.airlinemanager.cargo.domain.model.PlayerId;

/** Sets a route's cargo rate from the next game day. */
public interface ChangeRateUseCase {

    /**
     * @param routeId as the client sent it; anything that is not one of the player's open routes is not found
     * @param rate    {@code null} when the request had no whole number
     * @return the route after the change
     */
    CargoRouteView changeRate(PlayerId playerId, String routeId, Long rate);
}
