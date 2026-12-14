package com.airlinemanager.staff.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** {@code workers} missing or below 1 (400). */
public class InvalidWorkersException extends DomainException {

    public static final String CODE = "staff.invalid_workers";

    public InvalidWorkersException(String message) {
        super(CODE, message);
    }
}
