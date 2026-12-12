package com.airlinemanager.operations.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** The World context knows no airport with this code (404). */
public class AirportNotFoundException extends DomainException {

    public static final String CODE = "operations.airport_not_found";

    public AirportNotFoundException(Object iata) {
        super(CODE, "No airport " + iata);
    }
}
