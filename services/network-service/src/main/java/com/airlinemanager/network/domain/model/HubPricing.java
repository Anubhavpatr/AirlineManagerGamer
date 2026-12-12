package com.airlinemanager.network.domain.model;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * What a hub costs (ADR 0015): {@code (base + perPassenger × annualPassengers) × (1 + perOwnedHub ×
 * hubsOwned)}, rounded half up to whole CASH. The first hub ({@code hubsOwned = 0}) is free: see
 * {@link #isFree(int)}. Defaults 100,000, 0.01 and 0.5.
 */
public record HubPricing(long base, BigDecimal perPassenger, BigDecimal perOwnedHub) {

    public static final String INVALID = "network.invalid_hub_pricing";

    public HubPricing {
        Preconditions.require(base > 0, INVALID, "Hub base price must be positive");
        Preconditions.requireNonNull(perPassenger, INVALID, "Price per passenger is required");
        Preconditions.requireNonNull(perOwnedHub, INVALID, "Surcharge per owned hub is required");
        Preconditions.require(perPassenger.signum() >= 0, INVALID, "Price per passenger must not be negative");
        Preconditions.require(perOwnedHub.signum() >= 0, INVALID, "Surcharge per owned hub must not be negative");
    }

    /** The player's first hub costs nothing. */
    public boolean isFree(int hubsOwned) {
        Preconditions.require(hubsOwned >= 0, INVALID, "Hubs owned must not be negative");
        return hubsOwned == 0;
    }

    /** The price of a hub at an airport with {@code annualPassengers}, for a player who owns {@code hubsOwned}. */
    public Money priceFor(long annualPassengers, int hubsOwned) {
        Preconditions.require(annualPassengers >= 0, INVALID, "Yearly passengers must not be negative");
        if (isFree(hubsOwned)) {
            return Money.cash(0);
        }
        BigDecimal airport = BigDecimal.valueOf(base).add(perPassenger.multiply(BigDecimal.valueOf(annualPassengers)));
        BigDecimal surcharge = BigDecimal.ONE.add(perOwnedHub.multiply(BigDecimal.valueOf(hubsOwned)));
        try {
            return Money.cash(airport.multiply(surcharge).setScale(0, RoundingMode.HALF_UP).longValueExact());
        } catch (ArithmeticException e) {
            throw new InvariantViolationException(INVALID, "Hub price would overflow");
        }
    }
}
