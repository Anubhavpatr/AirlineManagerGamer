package com.airlinemanager.fleet.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** The route is not an active route of this player in Fleet's replica. */
public class RouteNotActiveException extends DomainException {

    public static final String CODE = "fleet.route_not_active";

    public RouteNotActiveException(String message) {
        super(CODE, message);
    }
}
