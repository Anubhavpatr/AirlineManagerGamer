package com.airlinemanager.wallet.domain.cashflow;

import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.wallet.domain.model.Currency;
import com.airlinemanager.wallet.domain.model.RequestId;

import java.time.Instant;

/**
 * One row of the cash-flow history: a credit or debit request the wallet answered (ADR 0025).
 *
 * @param requestedAmount the positive amount asked for, whatever the outcome
 * @param reason          the asker's reason code, kept as stored (a stored reason was valid when written)
 * @param balanceAfter    this currency's balance after the request; for a rejected debit, the unchanged balance
 * @param rejectionCode   set only for {@link MovementOutcome#DEBIT_REJECTED}
 */
public record WalletMovement(RequestId requestId, Instant occurredAt, MovementOutcome outcome, Currency currency,
                             long requestedAmount, String reason, long balanceAfter, String rejectionCode) {

    static final String INVALID = "wallet.invalid_movement";

    public WalletMovement {
        Preconditions.requireNonNull(requestId, INVALID, "requestId is required");
        Preconditions.requireNonNull(occurredAt, INVALID, "occurredAt is required");
        Preconditions.requireNonNull(outcome, INVALID, "outcome is required");
        Preconditions.requireNonNull(currency, INVALID, "currency is required");
        Preconditions.require(requestedAmount > 0, INVALID, "requestedAmount must be positive");
        Preconditions.require((outcome == MovementOutcome.DEBIT_REJECTED) == (rejectionCode != null), INVALID,
                "rejectionCode is set exactly for a rejected debit");
    }

    /** Credits positive, debits negative, a rejected debit zero. */
    public long amount() {
        return outcome.signedAmount(requestedAmount);
    }

    public CashFlowCategory category() {
        return CashFlowCategory.of(reason);
    }

    /** Where the next page starts when this is the last row of a page. */
    public HistoryCursor cursor() {
        return new HistoryCursor(occurredAt, requestId.value());
    }
}
