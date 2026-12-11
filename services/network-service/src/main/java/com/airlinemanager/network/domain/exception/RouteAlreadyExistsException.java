package com.airlinemanager.network.domain.exception;

import com.airlinemanager.domaincore.DomainException;
import com.airlinemanager.network.domain.model.AirportPair;

/** The player already has a pending or active route between these two airports (either direction). */
public class RouteAlreadyExistsException extends DomainException {

    public static final String CODE = "network.route_exists";

    public RouteAlreadyExistsException(AirportPair pair) {
        super(CODE, "A route between " + pair.first() + " and " + pair.second() + " is already open or pending");
    }
}
