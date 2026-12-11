package com.airlinemanager.fleet.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** The route is longer than the aircraft's range. */
public class OutOfRangeException extends DomainException {

    public static final String CODE = "fleet.out_of_range";

    public OutOfRangeException(String message) {
        super(CODE, message);
    }
}
