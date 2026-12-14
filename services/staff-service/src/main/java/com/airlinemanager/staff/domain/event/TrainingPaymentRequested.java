package com.airlinemanager.staff.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.TrainingArea;
import com.airlinemanager.staff.domain.model.TrainingStep;

import java.time.Instant;
import java.util.UUID;

/** The training cost is to be debited: {@code wallet.DebitRequested} {@code staff.training} in CASH (round 12, T-c). */
public record TrainingPaymentRequested(UUID eventId, Instant occurredAt, PlayerId playerId, UUID requestId,
                                       TrainingArea area, TrainingStep step, int workers, long amount)
        implements DomainEvent {
}
