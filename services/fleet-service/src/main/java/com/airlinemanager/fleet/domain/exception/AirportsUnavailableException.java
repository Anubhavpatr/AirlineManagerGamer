package com.airlinemanager.fleet.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** Runway categories could not be looked up right now (world-service down or answering unexpectedly). Retry later. */
public class AirportsUnavailableException extends DomainException {

    public static final String CODE = "fleet.airports_unavailable";

    public AirportsUnavailableException(String message) {
        super(CODE, message);
    }
}
