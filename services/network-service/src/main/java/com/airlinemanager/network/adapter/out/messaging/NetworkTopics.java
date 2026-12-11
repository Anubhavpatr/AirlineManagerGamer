package com.airlinemanager.network.adapter.out.messaging;

/** Topics this service writes to through its outbox. */
public final class NetworkTopics {

    /** All events of the Route aggregate, keyed by player id (so a player's routes stay in order). */
    public static final String ROUTE_EVENTS = "network.route.events.v1";

    /** The Wallet context's command topic (owned by wallet-service, ADR 0006), keyed by player id. */
    public static final String WALLET_COMMANDS = "wallet.wallet.commands.v1";

    private NetworkTopics() {
    }
}
