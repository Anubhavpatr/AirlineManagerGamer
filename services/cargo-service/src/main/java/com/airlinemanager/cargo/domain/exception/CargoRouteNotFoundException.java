package com.airlinemanager.cargo.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** The player has no such open route (404). */
public class CargoRouteNotFoundException extends DomainException {

    public static final String CODE = "cargo.route_not_found";

    public CargoRouteNotFoundException(String routeId) {
        super(CODE, "No open route " + routeId);
    }
}
