package com.airlinemanager.network.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/** An amount of one currency in whole units (the game has no fractional money). Never negative. */
public record Money(Currency currency, long amount) {

    public static final String INVALID_AMOUNT = "network.invalid_amount";

    public Money {
        Preconditions.requireNonNull(currency, INVALID_AMOUNT, "Currency is required");
        Preconditions.require(amount >= 0, INVALID_AMOUNT, "Amount must not be negative");
    }

    public static Money cash(long amount) {
        return new Money(Currency.CASH, amount);
    }
}
