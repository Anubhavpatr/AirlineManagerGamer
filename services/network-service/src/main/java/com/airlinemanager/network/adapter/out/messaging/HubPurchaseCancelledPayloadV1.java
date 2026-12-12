package com.airlinemanager.network.adapter.out.messaging;

/**
 * Payload of {@code network.HubPurchaseCancelled} v1 on {@code network.hub.events.v1} (ADR 0015).
 * {@code reason}: {@code wallet.insufficient_funds} or {@code network.payment_timeout}.
 */
public record HubPurchaseCancelledPayloadV1(String hubId, String playerId, String iata, String reason) {
}
