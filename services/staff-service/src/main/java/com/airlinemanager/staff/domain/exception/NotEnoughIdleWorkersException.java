package com.airlinemanager.staff.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** More workers than idle permanent staff to retire (409). */
public class NotEnoughIdleWorkersException extends DomainException {

    public static final String CODE = "staff.not_enough_idle_workers";

    public NotEnoughIdleWorkersException(String message) {
        super(CODE, message);
    }
}
