package com.airlinemanager.research.adapter.in.messaging;

/**
 * What this service knows about the published language of the contexts it listens to. Our own copy:
 * services never import each other's classes.
 */
public final class ConsumedTopics {

    public static final String PLAYER_EVENTS = "player.player.events.v1";
    public static final String PLAYER_CREATED = "player.PlayerCreated";

    public static final String WALLET_EVENTS = "wallet.wallet.events.v1";
    public static final String WALLET_CREDITED = "wallet.WalletCredited";
    public static final String WALLET_DEBITED = "wallet.WalletDebited";
    public static final String WALLET_DEBIT_REJECTED = "wallet.WalletDebitRejected";

    public static final String WORLD_EVENTS = "world.world.events.v1";
    public static final String GAME_WORLD_STARTED = "world.GameWorldStarted";

    private ConsumedTopics() {
    }
}
