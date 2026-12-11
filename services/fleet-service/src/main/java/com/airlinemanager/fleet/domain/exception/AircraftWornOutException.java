package com.airlinemanager.fleet.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** The aircraft's wear is at or above the take-off limit: it cannot be assigned until checked. */
public class AircraftWornOutException extends DomainException {

    public static final String CODE = "fleet.aircraft_worn_out";

    public AircraftWornOutException(String message) {
        super(CODE, message);
    }
}
