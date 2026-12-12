package com.airlinemanager.network.adapter.out.messaging;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Payload of {@code network.RouteOpened} v1 on {@code network.route.events.v1}: the route is paid
 * for and active. Coordinates in decimal degrees; {@code distanceKm}: great-circle, whole km.
 * {@code hubId} (additive, ADR 0015): the hub the route starts at; {@code null} for a route
 * requested before routes started at hubs. {@code fromMarketSize} and {@code toMarketSize}
 * (additive, ADR 0023, still v1): the airports' market sizes 1..10 when the route was requested;
 * left out of the JSON when unknown (routes from before round 7). Consumers read a missing size as 5.
 */
public record RouteOpenedPayloadV1(String routeId, String playerId, String from, String to, double fromLat,
                                   double fromLon, double toLat, double toLon, long distanceKm, String hubId,
                                   @JsonInclude(JsonInclude.Include.NON_NULL) Integer fromMarketSize,
                                   @JsonInclude(JsonInclude.Include.NON_NULL) Integer toMarketSize) {
}
