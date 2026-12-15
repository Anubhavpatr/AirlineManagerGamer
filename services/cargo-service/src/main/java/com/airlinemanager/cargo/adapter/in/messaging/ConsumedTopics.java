package com.airlinemanager.cargo.adapter.in.messaging;

/**
 * What this service knows about the published language of the contexts it listens to. Our own copy:
 * services never import each other's classes.
 */
public final class ConsumedTopics {

    public static final String ROUTE_EVENTS = "network.route.events.v1";
    public static final String ROUTE_OPENED = "network.RouteOpened";
    public static final String ROUTE_CLOSED = "network.RouteClosed";

    public static final String AIRCRAFT_EVENTS = "fleet.aircraft.events.v1";
    public static final String AIRCRAFT_ASSIGNED = "fleet.AircraftAssigned";
    public static final String AIRCRAFT_UNASSIGNED = "fleet.AircraftUnassigned";

    public static final String WORLD_EVENTS = "world.world.events.v1";
    public static final String GAME_WORLD_STARTED = "world.GameWorldStarted";

    public static final String RESEARCH_EVENTS = "research.research.events.v1";
    public static final String RESEARCH_COMPLETED = "research.ResearchCompleted";
    /** Effect kinds of {@code research.ResearchCompleted}. */
    public static final String CARGO_UNLOCKED = "CARGO_UNLOCKED";
    public static final String CARGO_SERVICE_UNLOCK = "CARGO_SERVICE_UNLOCK";

    public static final String WALLET_EVENTS = "wallet.wallet.events.v1";
    public static final String WALLET_CREDITED = "wallet.WalletCredited";
    public static final String WALLET_DEBITED = "wallet.WalletDebited";
    public static final String WALLET_DEBIT_REJECTED = "wallet.WalletDebitRejected";

    private ConsumedTopics() {
    }
}
