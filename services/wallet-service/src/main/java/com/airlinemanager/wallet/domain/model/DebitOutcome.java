package com.airlinemanager.wallet.domain.model;

/** What {@link Wallet#debit} did. Insufficient funds is an outcome, not an error. */
public enum DebitOutcome {
    /** The amount was taken; {@code WalletDebited} recorded. */
    DEBITED,
    /** The balance was too low; nothing changed; {@code WalletDebitRejected} recorded. */
    REJECTED
}
