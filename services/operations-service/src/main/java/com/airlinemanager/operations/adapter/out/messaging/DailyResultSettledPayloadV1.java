package com.airlinemanager.operations.adapter.out.messaging;

/**
 * Payload of {@code operations.DailyResultSettled} v1. {@code gameDay}: ISO date; money in whole CASH;
 * {@code passengers}: carried on both legs; {@code routes}: route lines of the day.
 */
public record DailyResultSettledPayloadV1(String playerId, String gameDay, long revenue, long costs, long profit,
                                          long passengers, int routes) {
}
