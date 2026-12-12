package com.airlinemanager.operations.adapter.out.messaging;

/** Payload of {@code operations.FaresChanged} v1. {@code effectiveFromGameDay}: ISO date of the game calendar. */
public record FaresChangedPayloadV1(String routeId, String playerId, long economy, long business, long first,
                                    String effectiveFromGameDay) {
}
