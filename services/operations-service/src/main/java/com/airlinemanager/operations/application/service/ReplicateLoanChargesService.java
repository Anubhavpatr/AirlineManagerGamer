package com.airlinemanager.operations.application.service;

import com.airlinemanager.operations.application.port.in.LoanEventFact;
import com.airlinemanager.operations.application.port.in.ReplicateLoanChargesUseCase;
import com.airlinemanager.operations.application.port.out.LoanChargeReplica;
import com.airlinemanager.operations.application.port.out.ProcessedEvents;
import com.airlinemanager.operations.domain.model.LoanCharge;
import org.springframework.transaction.annotation.Transactional;

/**
 * Applies one loan event to {@code loan_charge}, in one transaction with the inbox row (round 9 brief, B1).
 * Lock order: inbox PK, then the loan's row (inserted if absent with {@code ON CONFLICT DO NOTHING}, otherwise
 * loaded {@code PESSIMISTIC_WRITE}). The domain ignores an older {@code LoanTermsChanged} and never reopens a
 * closed loan, so redeliveries and reordering cannot raise a charge again.
 */
public class ReplicateLoanChargesService implements ReplicateLoanChargesUseCase {

    private final LoanChargeReplica replica;
    private final ProcessedEvents processedEvents;

    public ReplicateLoanChargesService(LoanChargeReplica replica, ProcessedEvents processedEvents) {
        this.replica = replica;
        this.processedEvents = processedEvents;
    }

    @Override
    @Transactional
    public Outcome loanEvent(LoanEventFact f) {
        if (!processedEvents.markProcessed(f.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        if (replica.insertIfAbsent(LoanCharge.first(f.loanId(), f.playerId(), f.event(), f.weeklyPayment(), f.at()))) {
            return Outcome.INSERTED;
        }
        LoanCharge current = replica.findForUpdate(f.loanId())
                .orElseThrow(() -> new IllegalStateException("No loan_charge row for " + f.loanId()));
        LoanCharge next = current.apply(f.event(), f.weeklyPayment(), f.at());
        if (next.equals(current)) {
            return Outcome.NO_CHANGE;
        }
        replica.save(next);
        return Outcome.UPDATED;
    }
}
