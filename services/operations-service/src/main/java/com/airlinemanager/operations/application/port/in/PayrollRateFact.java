package com.airlinemanager.operations.application.port.in;

import com.airlinemanager.operations.domain.model.PlayerId;

import java.time.Instant;
import java.util.UUID;

/**
 * A {@code staff.WorkforceChanged} v1 as this context reads it (round 10 brief, B1): the daily payroll and when it
 * changed ({@code changedAt}, the envelope's {@code occurredAt} when absent).
 */
public record PayrollRateFact(UUID eventId, PlayerId playerId, long dailyPayroll, Instant changedAt) {
}
