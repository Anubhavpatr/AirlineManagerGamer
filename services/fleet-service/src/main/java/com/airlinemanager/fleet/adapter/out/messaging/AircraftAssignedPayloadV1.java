package com.airlinemanager.fleet.adapter.out.messaging;

import java.util.List;

/**
 * Payload of {@code fleet.AircraftAssigned} v1. {@code departures} (sorted minutes of the week) is
 * additive in round 6 (ADR 0021), still v1: {@code weeklyRotations} is their count.
 */
public record AircraftAssignedPayloadV1(String aircraftId, String playerId, String routeId, int weeklyRotations,
                                        List<Integer> departures) {
}
