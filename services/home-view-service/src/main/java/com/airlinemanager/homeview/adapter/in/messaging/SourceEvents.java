package com.airlinemanager.homeview.adapter.in.messaging;

/**
 * What this service knows about the published language of the contexts it projects. Our own
 * copy: services never import each other's classes.
 */
public final class SourceEvents {

    public static final String PLAYER_TOPIC = "player.player.events.v1";
    public static final String PLAYER_CREATED = "player.PlayerCreated";
    public static final String PLAYER_PROFILE_UPDATED = "player.PlayerProfileUpdated";

    public static final String WALLET_TOPIC = "wallet.wallet.events.v1";
    public static final String WALLET_OPENED = "wallet.WalletOpened";
    public static final String WALLET_CREDITED = "wallet.WalletCredited";
    public static final String WALLET_DEBITED = "wallet.WalletDebited";

    private SourceEvents() {
    }
}
