package com.airlinemanager.homeview.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/** The Wallet context's balances as the Home screen's currency bar shows them (whole units). */
public record WalletSection(long cash, long credits, long prestige, long researchPoints) {

    public WalletSection {
        Preconditions.require(cash >= 0 && credits >= 0 && prestige >= 0 && researchPoints >= 0,
                "home.invalid_wallet_section", "Balances must not be negative");
    }
}
