package com.airlinemanager.banking.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** No loan of this player with that id (404); also another player's loan. */
public class LoanNotFoundException extends DomainException {

    public static final String CODE = "banking.loan_not_found";

    public LoanNotFoundException(String message) {
        super(CODE, message);
    }
}
