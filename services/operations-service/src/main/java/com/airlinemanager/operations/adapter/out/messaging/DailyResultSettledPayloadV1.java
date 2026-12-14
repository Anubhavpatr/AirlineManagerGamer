package com.airlinemanager.operations.adapter.out.messaging;

/**
 * Payload of {@code operations.DailyResultSettled} v1. {@code gameDay}: ISO date; money in whole CASH;
 * {@code passengers}: carried on both legs; {@code routes}: route lines of the day. Round 9 (additive, still v1):
 * {@code loanCharges} (one seventh of the weekly loan payments) and {@code structuralProfit}
 * ({@code profit − loanCharges}). Round 10 (additive, still v1; ADR 0036): {@code payroll} (the day's staff payroll);
 * {@code structuralProfit} is then {@code profit − loanCharges − payroll}.
 */
public record DailyResultSettledPayloadV1(String playerId, String gameDay, long revenue, long costs, long profit,
                                          long passengers, int routes, long loanCharges, long structuralProfit,
                                          long payroll) {
}
