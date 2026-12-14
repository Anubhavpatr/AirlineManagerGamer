package com.airlinemanager.homeview.domain.model;

import java.time.Instant;
import java.time.LocalDate;

/**
 * One day of the Home "last seven days" strip (round 9, ADR 0031): the day's {@code profit} and, for round 9
 * events, its {@code structuralProfit} ({@code null} for older events).
 */
public record ResultDayEntry(LocalDate gameDay, long profit, Long structuralProfit, Instant eventAt) {
}
