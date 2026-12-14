package com.airlinemanager.operations.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** A spending level outside −500..+500 (400). */
public class SpendingOutOfRangeException extends DomainException {

    public static final String CODE = "operations.spending_out_of_range";

    public SpendingOutOfRangeException(int level) {
        super(CODE, "The spending level is -500 to 500, not " + level);
    }
}
