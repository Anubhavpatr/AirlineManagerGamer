package com.airlinemanager.staff.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.staff.domain.model.PlayerId;

import java.time.Instant;
import java.util.UUID;

/**
 * {@code staff.WorkforceChanged} v1 (round 10 brief, A): jobs, permanent staff or the wages changed.
 * {@code changedAt} is the real instant of the change (= {@code occurredAt}).
 */
public record WorkforceChanged(UUID eventId, Instant occurredAt, PlayerId playerId, int jobs, int agencyWorkers,
                               int permanentWorkers, int idleWorkers, long dailyPayroll, Instant changedAt)
        implements DomainEvent {
}
