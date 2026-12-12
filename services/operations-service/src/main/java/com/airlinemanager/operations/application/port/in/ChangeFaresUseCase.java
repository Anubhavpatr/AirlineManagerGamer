package com.airlinemanager.operations.application.port.in;

import com.airlinemanager.operations.domain.model.Fares;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RouteId;

/** Sets a route's fares from the next game day (free in round 7, with a cooldown). */
public interface ChangeFaresUseCase {

    MarketView changeFares(PlayerId playerId, RouteId routeId, Fares fares);
}
