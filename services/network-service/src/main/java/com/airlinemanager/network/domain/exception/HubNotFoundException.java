package com.airlinemanager.network.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** No hub with this id belongs to the player (another player's hub is "not found" too). */
public class HubNotFoundException extends DomainException {

    public static final String CODE = "network.hub_not_found";

    public HubNotFoundException(String id) {
        super(CODE, "No hub " + id);
    }
}
