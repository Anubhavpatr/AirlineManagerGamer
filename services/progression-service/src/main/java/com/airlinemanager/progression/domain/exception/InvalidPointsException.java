package com.airlinemanager.progression.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** Points not a positive multiple of the step (400). */
public class InvalidPointsException extends DomainException {

    public static final String CODE = "progression.invalid_points";

    public InvalidPointsException(String message) {
        super(CODE, message);
    }
}
