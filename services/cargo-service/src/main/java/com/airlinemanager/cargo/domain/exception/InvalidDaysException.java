package com.airlinemanager.cargo.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** The number of days is not a whole number from 1 to 14 (400). */
public class InvalidDaysException extends DomainException {

    public static final String CODE = "cargo.invalid_days";

    public InvalidDaysException(String days) {
        super(CODE, "days must be a whole number from 1 to 14, got " + days);
    }
}
