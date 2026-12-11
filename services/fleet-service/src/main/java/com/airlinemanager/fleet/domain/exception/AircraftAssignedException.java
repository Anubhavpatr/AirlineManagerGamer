package com.airlinemanager.fleet.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** The cabin can be changed only while the aircraft is not assigned to a route. */
public class AircraftAssignedException extends DomainException {

    public static final String CODE = "fleet.aircraft_assigned";

    public AircraftAssignedException(String message) {
        super(CODE, message);
    }
}
