package com.airlinemanager.network.adapter.out.messaging;

/**
 * Payload of {@code network.RouteOpeningRequested} v1 on {@code network.route.events.v1}.
 * {@code from}/{@code to}: IATA codes; {@code cost}: whole CASH units, what the player pays;
 * {@code requestId}: the debit request sent to the wallet. Added in round 4 (additive, ADR 0015):
 * {@code hubId} (the hub at {@code from}), {@code grossCost} (before the discount) and
 * {@code discountPercent}.
 */
public record RouteOpeningRequestedPayloadV1(String routeId, String playerId, String from, String to, long cost,
                                             String requestId, String hubId, long grossCost, int discountPercent) {
}
