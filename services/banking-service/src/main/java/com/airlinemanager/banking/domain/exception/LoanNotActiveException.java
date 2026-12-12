package com.airlinemanager.banking.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** The loan is not in a state that allows this (still being disbursed, or closed) (409). Ours, additive. */
public class LoanNotActiveException extends DomainException {

    public static final String CODE = "banking.loan_not_active";

    public LoanNotActiveException(String message) {
        super(CODE, message);
    }
}
