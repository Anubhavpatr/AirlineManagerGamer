package com.airlinemanager.wallet.domain.model;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;

/**
 * An amount of one currency, in whole units (the game has no fractional money). Never negative,
 * never a {@code double}.
 */
public record Money(Currency currency, long amount) {

    public static final String INVALID_AMOUNT = "wallet.invalid_amount";

    public Money {
        Preconditions.requireNonNull(currency, INVALID_AMOUNT, "Currency is required");
        Preconditions.require(amount >= 0, INVALID_AMOUNT, "Amount must not be negative");
    }

    public static Money zero(Currency currency) {
        return new Money(currency, 0);
    }

    public boolean isZero() {
        return amount == 0;
    }

    public boolean isLessThan(Money other) {
        requireSameCurrency(other);
        return amount < other.amount;
    }

    public Money plus(Money other) {
        requireSameCurrency(other);
        try {
            return new Money(currency, Math.addExact(amount, other.amount));
        } catch (ArithmeticException e) {
            throw new InvariantViolationException("wallet.balance_overflow", "Balance would overflow");
        }
    }

    /** @throws InvariantViolationException if the result would be negative */
    public Money minus(Money other) {
        requireSameCurrency(other);
        return new Money(currency, amount - other.amount);
    }

    private void requireSameCurrency(Money other) {
        Preconditions.require(currency == other.currency, "wallet.currency_mismatch",
                "Cannot combine " + currency + " with " + other.currency);
    }
}
