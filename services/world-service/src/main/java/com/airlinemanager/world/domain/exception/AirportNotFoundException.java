package com.airlinemanager.world.domain.exception;

import com.airlinemanager.domaincore.DomainException;
import com.airlinemanager.world.domain.model.Iata;

/** No airport with this IATA code exists in the game world. */
public class AirportNotFoundException extends DomainException {

    public static final String CODE = "world.airport_not_found";

    public AirportNotFoundException(Iata iata) {
        super(CODE, "No airport with IATA code " + iata);
    }
}
