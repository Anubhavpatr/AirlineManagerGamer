package com.airlinemanager.banking.domain.event;

import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.banking.domain.model.PlayerId;
import com.airlinemanager.banking.domain.model.RequestId;
import com.airlinemanager.domaincore.DomainEvent;

import java.time.Instant;
import java.util.UUID;

/** One installment attempt: {@code wallet.DebitRequested} (CASH), reason {@code loan.installment}. */
public record InstallmentRequested(UUID eventId, Instant occurredAt, LoanId loanId, PlayerId playerId, RequestId requestId, int installment, long amount) implements DomainEvent {
}
