package com.airlinemanager.fleet.adapter.out.messaging;

/**
 * Payload of {@code fleet.AircraftOrdered} v1 on {@code fleet.aircraft.events.v1}. {@code price}: whole
 * CASH units; {@code requestId}: the debit request sent to the wallet with it.
 */
public record AircraftOrderedPayloadV1(String aircraftId, String playerId, String modelId, long price,
                                       String requestId) {
}
