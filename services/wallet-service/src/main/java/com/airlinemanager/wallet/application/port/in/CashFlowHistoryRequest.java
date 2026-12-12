package com.airlinemanager.wallet.application.port.in;

import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.wallet.domain.cashflow.HistoryCursor;
import com.airlinemanager.wallet.domain.model.Currency;
import com.airlinemanager.wallet.domain.model.PlayerId;

/**
 * One page of a player's own history in one currency (ADR 0025).
 *
 * @param before the cursor of the previous page's last row, or {@code null} for the newest page
 * @param limit  1..{@value #MAX_LIMIT}
 */
public record CashFlowHistoryRequest(PlayerId playerId, Currency currency, int limit, HistoryCursor before) {

    public static final String INVALID_LIMIT = "wallet.invalid_limit";
    public static final int DEFAULT_LIMIT = 50;
    public static final int MAX_LIMIT = 100;

    public CashFlowHistoryRequest {
        Preconditions.requireNonNull(playerId, "wallet.invalid_player", "playerId is required");
        Preconditions.requireNonNull(currency, "wallet.invalid_currency", "currency is required");
        Preconditions.require(limit >= 1 && limit <= MAX_LIMIT, INVALID_LIMIT,
                "limit must be between 1 and " + MAX_LIMIT);
    }
}
