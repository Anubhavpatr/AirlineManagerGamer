package com.airlinemanager.wallet.domain.cashflow;

import com.airlinemanager.domaincore.Preconditions;

/**
 * The sum and count of one player's movements with one reason and one outcome in a period: what
 * the database groups, before {@link CashFlowSummary} folds reasons into categories.
 */
public record ReasonTotal(String reason, MovementOutcome outcome, long amount, long count) {

    static final String INVALID = "wallet.invalid_total";

    public ReasonTotal {
        Preconditions.requireNonNull(outcome, INVALID, "outcome is required");
        Preconditions.require(amount >= 0 && count >= 0, INVALID, "amount and count are never negative");
    }
}
