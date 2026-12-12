package com.airlinemanager.banking.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** The bank needs a research the player has not completed (409). */
public class BankLockedException extends DomainException {

    public static final String CODE = "banking.bank_locked";

    public BankLockedException(String message) {
        super(CODE, message);
    }
}
