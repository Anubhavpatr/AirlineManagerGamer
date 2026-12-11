package com.airlinemanager.wallet.application.service;

import com.airlinemanager.wallet.application.port.in.GetWalletQuery;
import com.airlinemanager.wallet.application.port.in.WalletView;
import com.airlinemanager.wallet.application.port.out.WalletRepository;
import com.airlinemanager.wallet.domain.exception.WalletNotFoundException;
import com.airlinemanager.wallet.domain.model.PlayerId;
import org.springframework.transaction.annotation.Transactional;

public class GetWalletService implements GetWalletQuery {

    private final WalletRepository wallets;

    public GetWalletService(WalletRepository wallets) {
        this.wallets = wallets;
    }

    @Override
    @Transactional(readOnly = true)
    public WalletView getWallet(PlayerId playerId) {
        return wallets.findById(playerId)
                .map(WalletView::of)
                .orElseThrow(() -> new WalletNotFoundException(playerId));
    }
}
