package com.airlinemanager.network.adapter.out.messaging;

/**
 * Payload of {@code network.RouteOpeningCancelled} v1 on {@code network.route.events.v1}.
 * {@code reason}: {@code wallet.insufficient_funds} or {@code network.payment_timeout}.
 */
public record RouteOpeningCancelledPayloadV1(String routeId, String playerId, String reason) {
}
