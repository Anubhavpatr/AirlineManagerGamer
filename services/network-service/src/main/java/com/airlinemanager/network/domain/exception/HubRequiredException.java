package com.airlinemanager.network.domain.exception;

import com.airlinemanager.domaincore.DomainException;
import com.airlinemanager.network.domain.model.Iata;

/** Routes and audits start at a hub: the origin is not an ACTIVE hub of the player. */
public class HubRequiredException extends DomainException {

    public static final String CODE = "network.hub_required";

    public HubRequiredException(Iata origin) {
        super(CODE, origin + " is not one of your active hubs; routes start at a hub");
    }
}
