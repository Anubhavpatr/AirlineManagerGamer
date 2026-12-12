package com.airlinemanager.research.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** The R$ amount of a Lab conversion is outside {@code [minRp, maxRp]} (400). */
public class LabAmountOutOfRangeException extends DomainException {

    public static final String CODE = "research.lab_amount_out_of_range";

    private final long minRp;
    private final long maxRp;

    public LabAmountOutOfRangeException(long rp, long minRp, long maxRp) {
        super(CODE, "A conversion is " + minRp + " to " + maxRp + " R$, not " + rp);
        this.minRp = minRp;
        this.maxRp = maxRp;
    }

    public long minRp() {
        return minRp;
    }

    public long maxRp() {
        return maxRp;
    }
}
