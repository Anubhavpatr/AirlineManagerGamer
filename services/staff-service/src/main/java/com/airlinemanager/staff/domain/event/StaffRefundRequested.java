package com.airlinemanager.staff.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.staff.domain.model.PlayerId;

import java.time.Instant;
import java.util.UUID;

/**
 * Money of a hiring goes back to the player: {@code wallet.CreditRequested} {@code staff.refund} in CASH (the
 * workers beyond the jobs at payment time, or the whole cost of a debit that arrived after the timeout).
 */
public record StaffRefundRequested(UUID eventId, Instant occurredAt, PlayerId playerId, UUID refundRequestId,
                                   UUID hiringRequestId, long amount) implements DomainEvent {
}
