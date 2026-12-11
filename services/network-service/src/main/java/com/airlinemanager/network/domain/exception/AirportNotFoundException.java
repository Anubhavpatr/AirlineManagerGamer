package com.airlinemanager.network.domain.exception;

import com.airlinemanager.domaincore.DomainException;
import com.airlinemanager.network.domain.model.Iata;

/** The World context knows no airport with this code. */
public class AirportNotFoundException extends DomainException {

    public static final String CODE = "network.airport_not_found";

    public AirportNotFoundException(Iata iata) {
        super(CODE, "No airport " + iata);
    }
}
