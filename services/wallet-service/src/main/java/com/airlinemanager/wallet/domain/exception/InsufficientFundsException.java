package com.airlinemanager.wallet.domain.exception;

import com.airlinemanager.domaincore.DomainException;
import com.airlinemanager.wallet.domain.model.Money;

/**
 * A debit larger than the balance. Wallets never go negative. Since ADR 0006, {@code Wallet.debit}
 * answers with {@code WalletDebitRejected} instead of throwing; this code is reused there.
 */
public class InsufficientFundsException extends DomainException {

    public static final String CODE = "wallet.insufficient_funds";

    public InsufficientFundsException(Money requested, Money balance) {
        super(CODE, "Cannot debit " + requested.amount() + " " + requested.currency()
                + ": balance is " + balance.amount());
    }
}
