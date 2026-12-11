package com.airlinemanager.fleet.adapter.out.messaging;

/** Payload of {@code fleet.AircraftUnassigned} v1. {@code reason}: {@code player}, {@code route_closed} or {@code worn_out}. */
public record AircraftUnassignedPayloadV1(String aircraftId, String playerId, String routeId, String reason) {
}
