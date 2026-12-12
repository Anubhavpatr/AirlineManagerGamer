package com.airlinemanager.fleet.adapter.out.messaging;

/**
 * Payload of {@code fleet.AircraftSold} v1 (ADR 0020): the aircraft was sold to the market for
 * {@code value} (whole CASH units), credited by {@code wallet.CreditRequested} under {@code requestId}.
 */
public record AircraftSoldPayloadV1(String aircraftId, String playerId, String modelId, String registration,
                                    long value, String requestId) {
}
