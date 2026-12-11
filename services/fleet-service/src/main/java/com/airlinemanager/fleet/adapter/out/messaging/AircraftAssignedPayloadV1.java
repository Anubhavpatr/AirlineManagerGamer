package com.airlinemanager.fleet.adapter.out.messaging;

/** Payload of {@code fleet.AircraftAssigned} v1. */
public record AircraftAssignedPayloadV1(String aircraftId, String playerId, String routeId, int weeklyRotations) {
}
