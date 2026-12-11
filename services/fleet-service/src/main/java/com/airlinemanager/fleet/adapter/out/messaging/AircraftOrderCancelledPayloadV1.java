package com.airlinemanager.fleet.adapter.out.messaging;

/**
 * Payload of {@code fleet.AircraftOrderCancelled} v1. {@code reason}: the wallet's rejection code
 * (e.g. {@code wallet.insufficient_funds}) or {@code fleet.payment_timeout}.
 */
public record AircraftOrderCancelledPayloadV1(String aircraftId, String playerId, String reason) {
}
