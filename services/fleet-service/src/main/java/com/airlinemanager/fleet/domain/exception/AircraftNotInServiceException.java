package com.airlinemanager.fleet.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** Only an aircraft in service can do this (not while it waits for payment, nor once cancelled). */
public class AircraftNotInServiceException extends DomainException {

    public static final String CODE = "fleet.aircraft_not_in_service";

    public AircraftNotInServiceException(String message) {
        super(CODE, message);
    }
}
