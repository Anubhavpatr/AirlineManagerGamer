package com.airlinemanager.banking.domain.event;

import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.banking.domain.model.PlayerId;
import com.airlinemanager.banking.domain.model.RequestId;
import com.airlinemanager.domaincore.DomainEvent;

import java.time.Instant;
import java.util.UUID;

/** A repayment the player asked for: {@code wallet.DebitRequested} (CASH), reason {@code loan.repayment}. */
public record RepaymentRequested(UUID eventId, Instant occurredAt, LoanId loanId, PlayerId playerId, RequestId requestId, long amount) implements DomainEvent {
}
