package com.airlinemanager.homeview.adapter.in.messaging;

/** What this service knows about the Network context's published language. Our own copy. */
public final class NetworkEvents {

    public static final String ROUTE_TOPIC = "network.route.events.v1";
    public static final String ROUTE_OPENED = "network.RouteOpened";
    public static final String ROUTE_CLOSED = "network.RouteClosed";

    private NetworkEvents() {
    }
}
