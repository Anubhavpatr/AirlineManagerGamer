package com.airlinemanager.wallet.application.port.in;

/** Reaction to {@code player.PlayerCreated}. Idempotent: safe to call again with the same event. */
public interface OpenWalletForPlayerUseCase {

    Outcome openWallet(OpenWalletForPlayerCommand command);

    enum Outcome {
        OPENED,
        /** This event id was already processed: nothing done. */
        DUPLICATE_EVENT,
        /** The player already has a wallet: nothing done. */
        WALLET_ALREADY_EXISTS
    }
}
