package com.airlinemanager.fleet.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** An airport of the route has a lower runway category than the aircraft needs. */
public class RunwayTooShortException extends DomainException {

    public static final String CODE = "fleet.runway_too_short";

    public RunwayTooShortException(String message) {
        super(CODE, message);
    }
}
