package com.airlinemanager.wallet.adapter.in.messaging;

/**
 * The commands this service accepts on its own topic, keyed by player id. Wallet's published
 * language: askers (e.g. network-service) send these and read the answer, correlated by
 * {@code requestId}, on {@code wallet.wallet.events.v1} (ADR 0006).
 */
public final class WalletCommands {

    public static final String WALLET_COMMANDS_TOPIC = "wallet.wallet.commands.v1";
    public static final String CREDIT_REQUESTED = "wallet.CreditRequested";
    public static final String DEBIT_REQUESTED = "wallet.DebitRequested";

    private WalletCommands() {
    }
}
