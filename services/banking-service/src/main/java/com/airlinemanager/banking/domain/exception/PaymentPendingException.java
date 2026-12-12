package com.airlinemanager.banking.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** The loan already has a money request in flight (409). */
public class PaymentPendingException extends DomainException {

    public static final String CODE = "banking.payment_pending";

    public PaymentPendingException(String message) {
        super(CODE, message);
    }
}
