package com.airlinemanager.network.domain.exception;

import com.airlinemanager.domaincore.DomainException;
import com.airlinemanager.network.domain.model.Iata;

/** A route needs two different airports. */
public class SameAirportException extends DomainException {

    public static final String CODE = "network.same_airport";

    public SameAirportException(Iata iata) {
        super(CODE, "A route cannot start and end at " + iata);
    }
}
