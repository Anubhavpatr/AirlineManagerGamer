package com.airlinemanager.homeview.adapter.in.messaging;

/** What this service knows about the Network context's published language. Our own copy. */
public final class NetworkEvents {

    public static final String ROUTE_TOPIC = "network.route.events.v1";
    public static final String ROUTE_OPENED = "network.RouteOpened";
    public static final String ROUTE_CLOSED = "network.RouteClosed";

    /** Hub events (ADR 0014, produced per ADR 0015), key {@code playerId}. */
    public static final String HUB_TOPIC = "network.hub.events.v1";
    public static final String HUB_OPENED = "network.HubOpened";
    /** Not projected: a cancelled purchase never became a hub. */
    public static final String HUB_PURCHASE_CANCELLED = "network.HubPurchaseCancelled";

    private NetworkEvents() {
    }
}
