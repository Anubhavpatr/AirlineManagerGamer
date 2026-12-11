package com.airlinemanager.wallet.application.port.in;

import com.airlinemanager.wallet.domain.model.PlayerId;

public interface GetWalletQuery {

    /** @throws com.airlinemanager.wallet.domain.exception.WalletNotFoundException */
    WalletView getWallet(PlayerId playerId);
}
