package com.airlinemanager.network.adapter.out.messaging;

/**
 * Payload of {@code network.RouteOpened} v1 on {@code network.route.events.v1}: the route is paid
 * for and active. Coordinates in decimal degrees; {@code distanceKm}: great-circle, whole km.
 */
public record RouteOpenedPayloadV1(String routeId, String playerId, String from, String to, double fromLat,
                                   double fromLon, double toLat, double toLon, long distanceKm) {
}
