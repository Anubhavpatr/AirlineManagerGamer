package com.airlinemanager.fleet.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** The cabin layout breaks the cabin rule: economy + 2·business + 3·first within the cabin units, class caps, no negative counts, at least one seat. */
public class InvalidCabinException extends DomainException {

    public static final String CODE = "fleet.invalid_cabin";

    public InvalidCabinException(String message) {
        super(CODE, message);
    }
}
