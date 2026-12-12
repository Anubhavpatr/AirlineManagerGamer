package com.airlinemanager.fleet.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** A weekly schedule without departures, or with a departure that is not a minute of the week ({@code 0..10079}). */
public class InvalidScheduleException extends DomainException {

    public static final String CODE = "fleet.invalid_schedule";

    public InvalidScheduleException(String message) {
        super(CODE, message);
    }
}
