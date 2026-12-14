package com.airlinemanager.progression.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** An unknown tier filter (400). */
public class InvalidTierException extends DomainException {

    public static final String CODE = "progression.invalid_tier";

    public InvalidTierException(String message) {
        super(CODE, message);
    }
}
