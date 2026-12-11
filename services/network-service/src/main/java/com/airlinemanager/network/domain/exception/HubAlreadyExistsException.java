package com.airlinemanager.network.domain.exception;

import com.airlinemanager.domaincore.DomainException;
import com.airlinemanager.network.domain.model.Iata;

/** The player already owns, or is buying, a hub at this airport. */
public class HubAlreadyExistsException extends DomainException {

    public static final String CODE = "network.hub_exists";

    public HubAlreadyExistsException(Iata iata) {
        super(CODE, "You already have a hub at " + iata);
    }
}
