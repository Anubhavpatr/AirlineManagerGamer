package com.airlinemanager.banking.domain.event;

import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.banking.domain.model.PlayerId;
import com.airlinemanager.banking.domain.model.RequestId;
import com.airlinemanager.domaincore.DomainEvent;

import java.time.Instant;
import java.util.UUID;

/** A debit arrived after its request had timed out: {@code wallet.CreditRequested} (CASH), reason {@code loan.refund}. */
public record RefundRequested(UUID eventId, Instant occurredAt, LoanId loanId, PlayerId playerId, RequestId refundRequestId, RequestId refundedRequestId, long amount) implements DomainEvent {
}
