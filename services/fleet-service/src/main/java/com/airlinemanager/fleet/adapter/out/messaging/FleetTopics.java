package com.airlinemanager.fleet.adapter.out.messaging;

/** Topics this service writes to through its outbox. */
public final class FleetTopics {

    /** All events of the Aircraft aggregate, keyed by player id (so a player's fleet events stay in order). */
    public static final String AIRCRAFT_EVENTS = "fleet.aircraft.events.v1";

    /** The Wallet context's command topic (owned by wallet-service, ADR 0006), keyed by player id. */
    public static final String WALLET_COMMANDS = "wallet.wallet.commands.v1";

    private FleetTopics() {
    }
}
