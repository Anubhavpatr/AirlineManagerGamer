package com.airlinemanager.staff.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** No hiring request with this id for this player (404). */
public class HiringNotFoundException extends DomainException {

    public static final String CODE = "staff.hiring_not_found";

    public HiringNotFoundException(String message) {
        super(CODE, message);
    }
}
