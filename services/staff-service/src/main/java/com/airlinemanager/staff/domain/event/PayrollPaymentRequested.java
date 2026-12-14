package com.airlinemanager.staff.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.staff.domain.model.PlayerId;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A game day's payroll is to be debited: {@code wallet.DebitRequested} {@code staff.payroll} in CASH. */
public record PayrollPaymentRequested(UUID eventId, Instant occurredAt, PlayerId playerId, UUID requestId,
                                      LocalDate gameDay, long amount) implements DomainEvent {
}
