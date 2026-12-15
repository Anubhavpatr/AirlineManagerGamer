package com.airlinemanager.staff.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** An unknown or missing training area (400). */
public class InvalidAreaException extends DomainException {

    public static final String CODE = "staff.invalid_area";

    public InvalidAreaException(String message) {
        super(CODE, message);
    }
}
