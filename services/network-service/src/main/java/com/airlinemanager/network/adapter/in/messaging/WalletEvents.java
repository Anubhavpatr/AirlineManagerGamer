package com.airlinemanager.network.adapter.in.messaging;

/**
 * What this service knows about the Wallet context's published language (ADR 0006). Our own copy:
 * services never import each other's classes.
 */
public final class WalletEvents {

    public static final String WALLET_EVENTS_TOPIC = "wallet.wallet.events.v1";
    public static final String WALLET_DEBITED = "wallet.WalletDebited";
    public static final String WALLET_DEBIT_REJECTED = "wallet.WalletDebitRejected";

    private WalletEvents() {
    }
}
