package com.airlinemanager.banking.domain.event;

import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.banking.domain.model.LoanTermsChangeReason;
import com.airlinemanager.banking.domain.model.PlayerId;
import com.airlinemanager.domaincore.DomainEvent;

import java.time.Instant;
import java.util.UUID;

/**
 * {@code banking.LoanTermsChanged} v1 (round 9 brief, B2): a disbursed loan's weekly payment changed.
 * {@code changedAt} is the real instant of the change (= {@code occurredAt}).
 */
public record LoanTermsChanged(UUID eventId, Instant occurredAt, LoanId loanId, PlayerId playerId, long weeklyPayment,
                               int weeksLeft, long remaining, LoanTermsChangeReason reason, Instant changedAt)
        implements DomainEvent {
}
