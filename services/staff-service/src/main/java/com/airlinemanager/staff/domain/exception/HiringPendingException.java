package com.airlinemanager.staff.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** A hiring of this player still waits for the wallet (409). */
public class HiringPendingException extends DomainException {

    public static final String CODE = "staff.hiring_pending";

    public HiringPendingException(String message) {
        super(CODE, message);
    }
}
