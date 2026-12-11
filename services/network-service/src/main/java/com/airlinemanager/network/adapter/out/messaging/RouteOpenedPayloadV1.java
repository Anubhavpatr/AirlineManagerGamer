package com.airlinemanager.network.adapter.out.messaging;

/**
 * Payload of {@code network.RouteOpened} v1 on {@code network.route.events.v1}: the route is paid
 * for and active. Coordinates in decimal degrees; {@code distanceKm}: great-circle, whole km.
 * {@code hubId} (additive, ADR 0015): the hub the route starts at; {@code null} for a route
 * requested before routes started at hubs.
 */
public record RouteOpenedPayloadV1(String routeId, String playerId, String from, String to, double fromLat,
                                   double fromLon, double toLat, double toLon, long distanceKm, String hubId) {
}
