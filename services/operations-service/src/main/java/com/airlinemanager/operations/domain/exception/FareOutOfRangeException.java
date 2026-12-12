package com.airlinemanager.operations.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** A fare outside {@code ref / 2 .. 2 × ref} of its class (400). */
public class FareOutOfRangeException extends DomainException {

    public static final String CODE = "operations.fare_out_of_range";

    public FareOutOfRangeException(String message) {
        super(CODE, message);
    }
}
