package com.airlinemanager.fleet.adapter.out.messaging;

/** Payload of {@code fleet.AircraftDelivered} v1: the aircraft is paid for and in service. Seats per class. */
public record AircraftDeliveredPayloadV1(String aircraftId, String playerId, String modelId, String modelName,
                                         String registration, int economy, int business, int first) {
}
