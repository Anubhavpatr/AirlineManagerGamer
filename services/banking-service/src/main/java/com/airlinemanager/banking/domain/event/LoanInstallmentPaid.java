package com.airlinemanager.banking.domain.event;

import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.banking.domain.model.PlayerId;
import com.airlinemanager.domaincore.DomainEvent;

import java.time.Instant;
import java.util.UUID;

/** {@code banking.LoanInstallmentPaid} v1. */
public record LoanInstallmentPaid(UUID eventId, Instant occurredAt, LoanId loanId, PlayerId playerId, int installment, long amount, long remaining) implements DomainEvent {
}
