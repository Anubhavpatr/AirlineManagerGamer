package com.airlinemanager.banking.domain.event;

import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.banking.domain.model.PlayerId;
import com.airlinemanager.banking.domain.model.RequestId;
import com.airlinemanager.domaincore.DomainEvent;

import java.time.Instant;
import java.util.UUID;

/** The principal of a new loan: {@code wallet.CreditRequested} (CASH), reason {@code loan.disbursement}; re-sent with the same request id by the payment timeout. */
public record DisbursementRequested(UUID eventId, Instant occurredAt, LoanId loanId, PlayerId playerId, RequestId requestId, long amount) implements DomainEvent {
}
