package com.airlinemanager.domaincore;

/** Thrown by {@link Preconditions} when a value object or aggregate invariant is violated. */
public class InvariantViolationException extends DomainException {

    public InvariantViolationException(String code, String message) {
        super(code, message);
    }
}
