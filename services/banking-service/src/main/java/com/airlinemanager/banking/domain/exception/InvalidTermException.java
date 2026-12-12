package com.airlinemanager.banking.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** A term the bank does not offer, or a shortening that leaves less than one week (400). */
public class InvalidTermException extends DomainException {

    public static final String CODE = "banking.invalid_term";

    public InvalidTermException(String message) {
        super(CODE, message);
    }
}
