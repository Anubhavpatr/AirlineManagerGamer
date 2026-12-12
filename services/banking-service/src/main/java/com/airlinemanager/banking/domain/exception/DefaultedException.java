package com.airlinemanager.banking.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** The player has a defaulted loan: no new loan until it is repaid (409). */
public class DefaultedException extends DomainException {

    public static final String CODE = "banking.defaulted";

    public DefaultedException(String message) {
        super(CODE, message);
    }
}
