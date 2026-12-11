package com.airlinemanager.fleet.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** The aircraft already waits for the wallet's answer to a money request (one at a time). */
public class PaymentPendingException extends DomainException {

    public static final String CODE = "fleet.payment_pending";

    public PaymentPendingException(String message) {
        super(CODE, message);
    }
}
