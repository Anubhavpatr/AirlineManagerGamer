package com.airlinemanager.operations.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** The World context could not be asked for airport data (503). */
public class AirportsUnavailableException extends DomainException {

    public static final String CODE = "operations.airports_unavailable";

    public AirportsUnavailableException(String message) {
        super(CODE, message);
    }
}
