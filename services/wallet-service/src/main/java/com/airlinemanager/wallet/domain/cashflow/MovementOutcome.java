package com.airlinemanager.wallet.domain.cashflow;

/**
 * What happened to one credit or debit request, as stored in {@code wallet_request.outcome}
 * (ADR 0006). Owns the sign rules of the cash-flow history (ADR 0025).
 */
public enum MovementOutcome {

    CREDITED,
    DEBITED,
    /** The balance was too low: nothing moved. */
    DEBIT_REJECTED;

    /**
     * The movement's effect on the balance: a credit is positive, a debit negative and a rejected
     * debit zero. {@code requestedAmount} is the positive amount asked for.
     */
    public long signedAmount(long requestedAmount) {
        return switch (this) {
            case CREDITED -> requestedAmount;
            case DEBITED -> Math.negateExact(requestedAmount);
            case DEBIT_REJECTED -> 0L;
        };
    }

    /** Whether the summary counts it: only movements that changed the balance. */
    public boolean movedMoney() {
        return this != DEBIT_REJECTED;
    }
}
