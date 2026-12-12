package com.airlinemanager.banking.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** Outstanding at the bank plus the principal would exceed the bank's maximum (409). */
public class AmountOverLimitException extends DomainException {

    public static final String CODE = "banking.amount_over_limit";

    public AmountOverLimitException(String message) {
        super(CODE, message);
    }
}
