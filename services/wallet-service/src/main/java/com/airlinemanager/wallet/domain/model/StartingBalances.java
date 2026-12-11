package com.airlinemanager.wallet.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/** What every new wallet holds. Must name every {@link Currency} (zero is fine). */
public record StartingBalances(Map<Currency, Money> balances) {

    public StartingBalances {
        Preconditions.requireNonNull(balances, "wallet.invalid_starting_balances", "Starting balances are required");
        for (Currency currency : Currency.values()) {
            Money money = balances.get(currency);
            Preconditions.require(money != null, "wallet.invalid_starting_balances",
                    "Starting balance for " + currency + " is missing");
            Preconditions.require(money.currency() == currency, "wallet.invalid_starting_balances",
                    "Starting balance for " + currency + " is in " + money.currency());
        }
        balances = Collections.unmodifiableMap(new EnumMap<>(balances));
    }

    /** Convenience for configuration: plain amounts per currency. */
    public static StartingBalances of(Map<Currency, Long> amounts) {
        Map<Currency, Money> balances = new EnumMap<>(Currency.class);
        amounts.forEach((currency, amount) -> balances.put(currency, new Money(currency, amount)));
        return new StartingBalances(balances);
    }
}
