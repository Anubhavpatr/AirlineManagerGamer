package com.airlinemanager.network.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** Airports could not be looked up right now (world-service down or answering unexpectedly). Retry later. */
public class AirportsUnavailableException extends DomainException {

    public static final String CODE = "network.airports_unavailable";

    public AirportsUnavailableException(String message) {
        super(CODE, message);
    }
}
