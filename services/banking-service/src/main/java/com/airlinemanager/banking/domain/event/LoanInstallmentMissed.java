package com.airlinemanager.banking.domain.event;

import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.banking.domain.model.PlayerId;
import com.airlinemanager.domaincore.DomainEvent;

import java.time.Instant;
import java.util.UUID;

/** {@code banking.LoanInstallmentMissed} v1: the wallet refused an installment; {@code penalty} was added to the remainder. */
public record LoanInstallmentMissed(UUID eventId, Instant occurredAt, LoanId loanId, PlayerId playerId, int installment, long amount, long penalty, int consecutiveMisses) implements DomainEvent {
}
