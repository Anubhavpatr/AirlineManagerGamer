package com.airlinemanager.fleet.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** An order's quantity is missing or outside 1 to 10 aircraft (round 11, ADR 0039). */
public class InvalidQuantityException extends DomainException {

    public static final String CODE = "fleet.invalid_quantity";

    public InvalidQuantityException(String message) {
        super(CODE, message);
    }
}
