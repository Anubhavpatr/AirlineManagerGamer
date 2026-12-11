package com.airlinemanager.network.adapter.out.messaging;

/**
 * Payload of {@code network.HubOpened} v1 on {@code network.hub.events.v1} (ADR 0015): the hub is the
 * player's. Coordinates in decimal degrees; {@code runwayCategory} 1..10 (accepted aircraft categories
 * are {@code 1..runwayCategory}); {@code price} whole CASH units, 0 when {@code free}.
 */
public record HubOpenedPayloadV1(String hubId, String playerId, String iata, double latitude, double longitude,
                                 int runwayCategory, boolean free, long price) {
}
