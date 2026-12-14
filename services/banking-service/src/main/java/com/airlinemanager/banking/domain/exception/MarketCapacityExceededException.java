package com.airlinemanager.banking.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/**
 * Round 12 (brief M-b): the market principal outstanding plus the new principal is above the rating's capacity
 * (409). The ProblemDetail carries {@code capacity} and {@code outstanding}.
 */
public class MarketCapacityExceededException extends DomainException {

    public static final String CODE = "banking.market_capacity_exceeded";

    private final long capacity;
    private final long outstanding;

    public MarketCapacityExceededException(long capacity, long outstanding, String message) {
        super(CODE, message);
        this.capacity = capacity;
        this.outstanding = outstanding;
    }

    public long capacity() {
        return capacity;
    }

    public long outstanding() {
        return outstanding;
    }
}
