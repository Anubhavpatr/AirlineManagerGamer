package com.airlinemanager.wallet.config;

import com.airlinemanager.wallet.domain.model.Currency;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Map;

/**
 * {@code app.wallet.starting-balances.<currency>}: what every new wallet holds. A game-design
 * setting; every currency must be listed (validated by {@code StartingBalances} at startup).
 */
@ConfigurationProperties(prefix = "app.wallet")
public record StartingBalancesProperties(Map<Currency, Long> startingBalances) {
}
