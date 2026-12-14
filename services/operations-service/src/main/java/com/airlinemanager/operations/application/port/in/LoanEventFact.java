package com.airlinemanager.operations.application.port.in;

import com.airlinemanager.operations.domain.model.LoanCharge;
import com.airlinemanager.operations.domain.model.PlayerId;

import java.time.Instant;
import java.util.UUID;

/**
 * A {@code banking.loan.events.v1} event as this context reads it (round 9 brief, B1). {@code weeklyPayment} is
 * {@code null} for {@code LoanRepaid} and {@code LoanDefaulted}; {@code at} is {@code changedAt} for
 * {@code LoanTermsChanged} (the envelope's {@code occurredAt} when missing), else {@code occurredAt}.
 */
public record LoanEventFact(UUID eventId, LoanCharge.LoanEvent event, UUID loanId, PlayerId playerId,
                            Long weeklyPayment, Instant at) {
}
