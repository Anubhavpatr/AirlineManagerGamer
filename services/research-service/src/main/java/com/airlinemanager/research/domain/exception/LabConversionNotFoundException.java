package com.airlinemanager.research.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** No Lab conversion of this player with that id (404); also another player's. */
public class LabConversionNotFoundException extends DomainException {

    public static final String CODE = "research.lab_conversion_not_found";

    public LabConversionNotFoundException(Object subject) {
        super(CODE, "No Lab conversion " + subject);
    }
}
