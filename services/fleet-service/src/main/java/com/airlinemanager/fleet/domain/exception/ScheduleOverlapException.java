package com.airlinemanager.fleet.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** Two round-trip blocks of a weekly schedule overlap (checked modulo the week, so Sunday wraps into Monday). */
public class ScheduleOverlapException extends DomainException {

    public static final String CODE = "fleet.schedule_overlap";

    public ScheduleOverlapException(String message) {
        super(CODE, message);
    }
}
