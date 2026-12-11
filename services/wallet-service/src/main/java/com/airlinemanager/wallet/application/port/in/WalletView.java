package com.airlinemanager.wallet.application.port.in;

import com.airlinemanager.wallet.domain.model.Currency;
import com.airlinemanager.wallet.domain.model.Money;
import com.airlinemanager.wallet.domain.model.PlayerId;
import com.airlinemanager.wallet.domain.model.Wallet;

import java.util.Map;

/** Read view of a wallet: every currency's balance. */
public record WalletView(PlayerId playerId, Map<Currency, Money> balances) {

    public static WalletView of(Wallet wallet) {
        return new WalletView(wallet.id(), wallet.balances());
    }

    public long amount(Currency currency) {
        return balances.get(currency).amount();
    }
}
