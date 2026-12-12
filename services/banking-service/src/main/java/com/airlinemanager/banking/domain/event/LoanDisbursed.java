package com.airlinemanager.banking.domain.event;

import com.airlinemanager.banking.domain.model.BankId;
import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.banking.domain.model.PlayerId;
import com.airlinemanager.domaincore.DomainEvent;

import java.time.Instant;
import java.util.UUID;

/** {@code banking.LoanDisbursed} v1: the principal was credited, the loan is ACTIVE. */
public record LoanDisbursed(UUID eventId, Instant occurredAt, LoanId loanId, PlayerId playerId, BankId bankId, long principal, int annualRateBp, long charges, long total, long weeklyPayment, int termWeeks) implements DomainEvent {
}
