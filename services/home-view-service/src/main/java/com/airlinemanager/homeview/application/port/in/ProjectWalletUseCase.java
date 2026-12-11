package com.airlinemanager.homeview.application.port.in;

/** Projects Wallet context events into the dashboard. Idempotent and order-tolerant. */
public interface ProjectWalletUseCase {

    ProjectionOutcome walletOpened(WalletOpenedFact fact);

    /** A credit or debit: replaces the balances unless a later wallet event was already applied. */
    ProjectionOutcome walletBalancesChanged(WalletBalancesChangedFact fact);
}
