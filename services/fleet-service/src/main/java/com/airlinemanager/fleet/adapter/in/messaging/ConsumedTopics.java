package com.airlinemanager.fleet.adapter.in.messaging;

/**
 * What this service knows about the published language of the contexts it listens to. Our own
 * copy: services never import each other's classes.
 */
public final class ConsumedTopics {

    public static final String WALLET_EVENTS = "wallet.wallet.events.v1";
    public static final String WALLET_DEBITED = "wallet.WalletDebited";
    public static final String WALLET_DEBIT_REJECTED = "wallet.WalletDebitRejected";

    public static final String ROUTE_EVENTS = "network.route.events.v1";
    public static final String ROUTE_OPENED = "network.RouteOpened";
    public static final String ROUTE_CLOSED = "network.RouteClosed";

    /** Round 8 (ADR 0028): {@code ResearchCompleted} v1, {@code AIRCRAFT_UNLOCK} effects. */
    public static final String RESEARCH_EVENTS = "research.research.events.v1";
    public static final String RESEARCH_COMPLETED = "research.ResearchCompleted";
    public static final String AIRCRAFT_UNLOCK = "AIRCRAFT_UNLOCK";
    /** Round 11 (ADR 0039): {@code ResearchCompleted} v1 effect, the player's new total purchase discount cap in bp. */
    public static final String PURCHASE_DISCOUNT_CAP_BP = "PURCHASE_DISCOUNT_CAP_BP";

    public static final String WORLD_EVENTS = "world.world.events.v1";
    public static final String GAME_WORLD_STARTED = "world.GameWorldStarted";

    private ConsumedTopics() {
    }
}
