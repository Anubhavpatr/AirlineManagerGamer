package com.airlinemanager.banking.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** No bank with that id (404). Ours, additive to the brief's codes. */
public class BankNotFoundException extends DomainException {

    public static final String CODE = "banking.bank_not_found";

    public BankNotFoundException(String message) {
        super(CODE, message);
    }
}
