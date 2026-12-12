package com.airlinemanager.operations.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** An audit needs two different airports (400). */
public class SameAirportException extends DomainException {

    public static final String CODE = "operations.same_airport";

    public SameAirportException(Object iata) {
        super(CODE, "An audit needs two different airports, got " + iata + " twice");
    }
}
