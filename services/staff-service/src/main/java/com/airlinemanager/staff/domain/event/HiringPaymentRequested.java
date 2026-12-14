package com.airlinemanager.staff.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.staff.domain.model.PlayerId;

import java.time.Instant;
import java.util.UUID;

/** The hiring cost is to be debited: {@code wallet.DebitRequested} {@code staff.hiring} in CASH. */
public record HiringPaymentRequested(UUID eventId, Instant occurredAt, PlayerId playerId, UUID requestId, int workers,
                                     long amount) implements DomainEvent {
}
