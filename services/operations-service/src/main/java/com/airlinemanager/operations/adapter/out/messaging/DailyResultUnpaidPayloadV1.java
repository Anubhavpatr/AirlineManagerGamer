package com.airlinemanager.operations.adapter.out.messaging;

/**
 * Payload of {@code operations.DailyResultUnpaid} v1: the refused loss, carried into the next settled day.
 * Round 9 (additive, still v1): the day's {@code profit} (round 7 meaning: {@code revenue − costs}),
 * {@code revenue}, {@code costs}, {@code loanCharges} and {@code structuralProfit}. Round 10 (additive, still v1;
 * ADR 0036): {@code payroll}.
 */
public record DailyResultUnpaidPayloadV1(String playerId, String gameDay, long amount, String reason, long profit,
                                         long revenue, long costs, long loanCharges, long structuralProfit,
                                         long payroll) {
}
