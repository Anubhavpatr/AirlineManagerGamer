package com.airlinemanager.operations.adapter.out.messaging;

/** Payload of {@code operations.DailyResultUnpaid} v1: the refused loss, carried into the next settled day. */
public record DailyResultUnpaidPayloadV1(String playerId, String gameDay, long amount, String reason) {
}
