package com.airlinemanager.fleet.adapter.out.messaging;

/** Payload of {@code fleet.MaintenanceCheckCompleted} v1. {@code check}: {@code A} or {@code D}. */
public record MaintenanceCheckCompletedPayloadV1(String aircraftId, String playerId, String check) {
}
