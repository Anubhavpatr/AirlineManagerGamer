package com.airlinemanager.progression.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** Not one of the five allocatable passenger characteristics (400). */
public class InvalidCharacteristicException extends DomainException {

    public static final String CODE = "progression.invalid_characteristic";

    public InvalidCharacteristicException(String message) {
        super(CODE, message);
    }
}
