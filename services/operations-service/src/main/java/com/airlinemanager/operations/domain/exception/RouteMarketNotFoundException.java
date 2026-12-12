package com.airlinemanager.operations.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** No market of this player for the route (404); also another player's route. */
public class RouteMarketNotFoundException extends DomainException {

    public static final String CODE = "operations.route_market_not_found";

    public RouteMarketNotFoundException(Object routeId) {
        super(CODE, "No route market " + routeId);
    }
}
