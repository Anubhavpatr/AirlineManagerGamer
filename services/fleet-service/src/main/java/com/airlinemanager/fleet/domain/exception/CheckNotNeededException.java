package com.airlinemanager.fleet.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** A check is allowed only when wear is above the check threshold. */
public class CheckNotNeededException extends DomainException {

    public static final String CODE = "fleet.check_not_needed";

    public CheckNotNeededException(String message) {
        super(CODE, message);
    }
}
