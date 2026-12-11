package com.airlinemanager.network.application.port.out;

/** A hub's {@code ACTIVE} routes: how many, and their total great-circle length in whole km. */
public record HubRouteStats(int routeCount, long totalRouteKm) {

    public static final HubRouteStats NONE = new HubRouteStats(0, 0);
}
