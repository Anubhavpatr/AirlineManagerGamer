package com.airlinemanager.progression.application.port.in;

import com.airlinemanager.progression.domain.model.PlayerId;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * {@code operations.DailyResultSettled} or {@code DailyResultUnpaid} v1 as progression needs it. The round 9
 * fields are {@code null} for older events; {@code unpaidAmount} is the unpaid event's {@code amount}
 * ({@code null} for a settled day).
 */
public record DailyResultFact(UUID eventId, Instant occurredAt, PlayerId playerId, LocalDate gameDay,
                              Long structuralProfit, Long profit, Long unpaidAmount) {
}
