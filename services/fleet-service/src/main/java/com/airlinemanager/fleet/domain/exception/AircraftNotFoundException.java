package com.airlinemanager.fleet.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** No aircraft with this id belongs to the player (another player's aircraft is "not found" too). */
public class AircraftNotFoundException extends DomainException {

    public static final String CODE = "fleet.aircraft_not_found";

    public AircraftNotFoundException(String message) {
        super(CODE, message);
    }
}
