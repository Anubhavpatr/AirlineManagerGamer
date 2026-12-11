package com.airlinemanager.network.domain.model;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;

/** The audit fee (ADR 0015): {@code costPerStar × trafficStars(destination)} CASH. Default 10,000. */
public record AuditPricing(long costPerStar) {

    public static final String INVALID = "network.invalid_audit_pricing";

    public AuditPricing {
        Preconditions.require(costPerStar > 0, INVALID, "Audit cost per star must be positive");
    }

    public Money feeFor(AirportMarket destination) {
        Preconditions.requireNonNull(destination, INVALID, "Destination is required");
        try {
            return Money.cash(Math.multiplyExact(costPerStar, (long) destination.trafficStars()));
        } catch (ArithmeticException e) {
            throw new InvariantViolationException(INVALID, "Audit fee would overflow");
        }
    }
}
