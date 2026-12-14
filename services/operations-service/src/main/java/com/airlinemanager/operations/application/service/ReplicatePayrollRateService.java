package com.airlinemanager.operations.application.service;

import com.airlinemanager.operations.application.port.in.PayrollRateFact;
import com.airlinemanager.operations.application.port.in.ReplicatePayrollRateUseCase;
import com.airlinemanager.operations.application.port.out.PayrollRateReplica;
import com.airlinemanager.operations.application.port.out.ProcessedEvents;
import com.airlinemanager.operations.domain.model.PayrollRate;
import org.springframework.transaction.annotation.Transactional;

/**
 * Applies one {@code staff.WorkforceChanged} to {@code payroll_rate}, in one transaction with the inbox row (round
 * 10 brief, B1). Lock order: inbox PK, then the player's row (inserted if absent with {@code ON CONFLICT DO
 * NOTHING}, otherwise loaded {@code PESSIMISTIC_WRITE}). The newer {@code changedAt} wins.
 */
public class ReplicatePayrollRateService implements ReplicatePayrollRateUseCase {

    private final PayrollRateReplica replica;
    private final ProcessedEvents processedEvents;

    public ReplicatePayrollRateService(PayrollRateReplica replica, ProcessedEvents processedEvents) {
        this.replica = replica;
        this.processedEvents = processedEvents;
    }

    @Override
    @Transactional
    public Outcome workforceChanged(PayrollRateFact f) {
        if (!processedEvents.markProcessed(f.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        if (replica.insertIfAbsent(new PayrollRate(f.playerId(), f.dailyPayroll(), f.changedAt()))) {
            return Outcome.INSERTED;
        }
        PayrollRate current = replica.findForUpdate(f.playerId())
                .orElseThrow(() -> new IllegalStateException("No payroll_rate row for " + f.playerId()));
        PayrollRate next = current.apply(f.dailyPayroll(), f.changedAt());
        if (next.equals(current)) {
            return Outcome.NO_CHANGE;
        }
        replica.save(next);
        return Outcome.UPDATED;
    }
}
