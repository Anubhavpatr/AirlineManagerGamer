package com.airlinemanager.operations.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** The route is closed: fares cannot change and nothing can be simulated (409). */
public class RouteClosedException extends DomainException {

    public static final String CODE = "operations.route_closed";

    public RouteClosedException(Object routeId) {
        super(CODE, "Route " + routeId + " is closed");
    }
}
