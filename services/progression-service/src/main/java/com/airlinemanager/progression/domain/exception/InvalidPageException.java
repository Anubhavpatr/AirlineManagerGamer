package com.airlinemanager.progression.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** A negative or malformed page (400). */
public class InvalidPageException extends DomainException {

    public static final String CODE = "progression.invalid_page";

    public InvalidPageException(String message) {
        super(CODE, message);
    }
}
