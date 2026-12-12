package com.airlinemanager.wallet.application.port.in;

import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.wallet.domain.model.Currency;
import com.airlinemanager.wallet.domain.model.PlayerId;

import java.time.Instant;

/**
 * A player's own income and expenses in one currency over {@code [from, to)}. {@code from} and
 * {@code to} may be {@code null}: the service fills them in ({@code CashFlowPeriod.resolve}).
 */
public record CashFlowSummaryRequest(PlayerId playerId, Currency currency, Instant from, Instant to) {

    public CashFlowSummaryRequest {
        Preconditions.requireNonNull(playerId, "wallet.invalid_player", "playerId is required");
        Preconditions.requireNonNull(currency, "wallet.invalid_currency", "currency is required");
    }
}
