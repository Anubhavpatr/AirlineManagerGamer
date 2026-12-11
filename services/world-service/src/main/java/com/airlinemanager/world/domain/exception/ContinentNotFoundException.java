package com.airlinemanager.world.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** The code is not one of the six continents ({@code AF, AS, EU, NA, SA, OC}). */
public class ContinentNotFoundException extends DomainException {

    public static final String CODE = "world.continent_not_found";

    public ContinentNotFoundException(String code) {
        super(CODE, "No continent with code " + code);
    }
}
