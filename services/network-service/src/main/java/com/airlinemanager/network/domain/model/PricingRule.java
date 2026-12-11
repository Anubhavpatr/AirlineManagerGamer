package com.airlinemanager.network.domain.model;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;

/**
 * What opening a route costs: {@code base + perKm × distanceKm} CASH, in whole units. Both numbers
 * are game-design settings (ADR 0008; defaults 50,000 and 100).
 */
public record PricingRule(long base, long perKm) {

    public static final String INVALID = "network.invalid_pricing_rule";

    public PricingRule {
        Preconditions.require(base >= 0, INVALID, "Base cost must not be negative");
        Preconditions.require(perKm >= 0, INVALID, "Cost per km must not be negative");
    }

    public Money openingCost(long distanceKm) {
        Preconditions.require(distanceKm >= 0, INVALID, "Distance must not be negative");
        try {
            return Money.cash(Math.addExact(base, Math.multiplyExact(perKm, distanceKm)));
        } catch (ArithmeticException e) {
            throw new InvariantViolationException(INVALID, "Opening cost would overflow");
        }
    }
}
