package com.airlinemanager.network.domain.exception;

import com.airlinemanager.domaincore.DomainException;
import com.airlinemanager.network.domain.model.RouteId;
import com.airlinemanager.network.domain.model.RouteStatus;

/** Only an active route can be closed. */
public class RouteNotActiveException extends DomainException {

    public static final String CODE = "network.route_not_active";

    public RouteNotActiveException(RouteId id, RouteStatus status) {
        super(CODE, "Route " + id + " is " + status + ", not ACTIVE");
    }
}
