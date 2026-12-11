package com.airlinemanager.network.adapter.out.messaging;

/** Payload of {@code network.RouteClosed} v1 on {@code network.route.events.v1}. */
public record RouteClosedPayloadV1(String routeId, String playerId) {
}
