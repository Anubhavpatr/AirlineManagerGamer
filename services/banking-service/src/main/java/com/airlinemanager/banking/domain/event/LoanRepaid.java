package com.airlinemanager.banking.domain.event;

import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.banking.domain.model.PlayerId;
import com.airlinemanager.domaincore.DomainEvent;

import java.time.Instant;
import java.util.UUID;

/** {@code banking.LoanRepaid} v1: nothing is owed any more, the loan is CLOSED. */
public record LoanRepaid(UUID eventId, Instant occurredAt, LoanId loanId, PlayerId playerId) implements DomainEvent {
}
