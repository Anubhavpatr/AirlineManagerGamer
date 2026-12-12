package com.airlinemanager.fleet.adapter.out.messaging;

/**
 * Payload of {@code fleet.AircraftDeliveryScheduled} v1 (ADR 0020): the purchase is paid and the
 * aircraft arrives at {@code deliveryDueAt} (ISO-8601 UTC); {@code fleet.AircraftDelivered} follows then.
 */
public record AircraftDeliveryScheduledPayloadV1(String aircraftId, String playerId, String modelId,
                                                 String registration, String deliveryDueAt) {
}
