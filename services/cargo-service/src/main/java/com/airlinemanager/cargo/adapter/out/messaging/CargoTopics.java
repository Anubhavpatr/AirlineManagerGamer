package com.airlinemanager.cargo.adapter.out.messaging;

/** Topics this service writes. */
public final class CargoTopics {

    /** Owned: {@code cargo.CargoServicesChanged}, key {@code playerId}. */
    public static final String SERVICES_EVENTS = "cargo.services.events.v1";
    /** The Wallet context's command topic (its published language, ADR 0006). */
    public static final String WALLET_COMMANDS = "wallet.wallet.commands.v1";

    private CargoTopics() {
    }
}
