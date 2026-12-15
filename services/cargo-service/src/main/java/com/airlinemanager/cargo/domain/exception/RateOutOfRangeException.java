package com.airlinemanager.cargo.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** The rate is missing, not a whole number or outside its bounds (400). */
public class RateOutOfRangeException extends DomainException {

    public static final String CODE = "cargo.rate_out_of_range";

    public RateOutOfRangeException(Long rate, long min, long max) {
        super(CODE, "The rate must be a whole number from " + min + " to " + max + " CASH per tonne, got " + rate);
    }
}
