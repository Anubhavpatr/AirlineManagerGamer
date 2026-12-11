package com.airlinemanager.wallet.adapter.in.web;

import com.airlinemanager.wallet.application.port.in.WalletView;
import com.airlinemanager.wallet.domain.model.Currency;

/** Same shape as the Home screen's {@code wallet} block (ARCHITECTURE.md section 6). */
record WalletResponse(String playerId, long cash, long credits, long prestige, long researchPoints) {

    static WalletResponse from(WalletView wallet) {
        return new WalletResponse(wallet.playerId().toString(),
                wallet.amount(Currency.CASH),
                wallet.amount(Currency.CREDITS),
                wallet.amount(Currency.PRESTIGE),
                wallet.amount(Currency.RESEARCH_POINTS));
    }
}
