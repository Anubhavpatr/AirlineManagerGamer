package com.airlinemanager.fleet.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** The weekly rotations do not fit into the aircraft's 168 game hours a week (or are fewer than 1). */
public class WeeklyHoursExceededException extends DomainException {

    public static final String CODE = "fleet.weekly_hours_exceeded";

    public WeeklyHoursExceededException(String message) {
        super(CODE, message);
    }
}
