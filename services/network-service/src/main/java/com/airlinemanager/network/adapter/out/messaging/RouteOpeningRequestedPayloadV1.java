package com.airlinemanager.network.adapter.out.messaging;

/**
 * Payload of {@code network.RouteOpeningRequested} v1 on {@code network.route.events.v1}.
 * {@code from}/{@code to}: IATA codes; {@code cost}: whole CASH units; {@code requestId}: the debit
 * request sent to the wallet.
 */
public record RouteOpeningRequestedPayloadV1(String routeId, String playerId, String from, String to, long cost,
                                             String requestId) {
}
