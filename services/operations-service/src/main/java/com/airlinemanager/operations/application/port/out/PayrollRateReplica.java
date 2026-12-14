package com.airlinemanager.operations.application.port.out;

import com.airlinemanager.operations.domain.model.PayrollRate;
import com.airlinemanager.operations.domain.model.PlayerId;

import java.util.Optional;

/** {@code payroll_rate}: Operations' replica of the player's daily payroll (round 10 brief, B1). */
public interface PayrollRateReplica {

    /** {@code INSERT … ON CONFLICT DO NOTHING}; {@code true} if this call inserted the row. */
    boolean insertIfAbsent(PayrollRate rate);

    /** The player's row under {@code PESSIMISTIC_WRITE}. */
    Optional<PayrollRate> findForUpdate(PlayerId playerId);

    void save(PayrollRate rate);

    /** Plain read (the settlement). */
    Optional<PayrollRate> find(PlayerId playerId);
}
