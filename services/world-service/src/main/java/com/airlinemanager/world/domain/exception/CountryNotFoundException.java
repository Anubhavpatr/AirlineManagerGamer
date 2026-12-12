package com.airlinemanager.world.domain.exception;

import com.airlinemanager.domaincore.DomainException;
import com.airlinemanager.world.domain.model.CountryCode;

/** No country with this ISO code exists in the game world. */
public class CountryNotFoundException extends DomainException {

    public static final String CODE = "world.country_not_found";

    public CountryNotFoundException(CountryCode code) {
        super(CODE, "No country with code " + code);
    }
}
