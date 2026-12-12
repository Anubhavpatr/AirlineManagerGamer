package com.airlinemanager.banking.domain.event;

import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.banking.domain.model.PlayerId;
import com.airlinemanager.domaincore.DomainEvent;

import java.time.Instant;
import java.util.UUID;

/** {@code banking.LoanDefaulted} v1: the third refused installment in a row; no new loan until this one is repaid. */
public record LoanDefaulted(UUID eventId, Instant occurredAt, LoanId loanId, PlayerId playerId, long remaining) implements DomainEvent {
}
