package com.airlinemanager.network.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** No route with this id belongs to the player (another player's route is "not found" too). */
public class RouteNotFoundException extends DomainException {

    public static final String CODE = "network.route_not_found";

    public RouteNotFoundException(String id) {
        super(CODE, "No route " + id);
    }
}
