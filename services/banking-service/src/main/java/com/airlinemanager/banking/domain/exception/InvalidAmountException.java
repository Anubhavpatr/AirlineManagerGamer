package com.airlinemanager.banking.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** A principal below the minimum, or a repayment outside 1..remaining (400). */
public class InvalidAmountException extends DomainException {

    public static final String CODE = "banking.invalid_amount";

    public InvalidAmountException(String message) {
        super(CODE, message);
    }
}
