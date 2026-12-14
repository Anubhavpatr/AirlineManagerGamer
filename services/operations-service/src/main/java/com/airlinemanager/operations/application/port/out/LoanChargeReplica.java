package com.airlinemanager.operations.application.port.out;

import com.airlinemanager.operations.domain.model.LoanCharge;
import com.airlinemanager.operations.domain.model.PlayerId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** {@code loan_charge}: Operations' replica of the player's bank loans (round 9 brief, B1). */
public interface LoanChargeReplica {

    /** {@code INSERT … ON CONFLICT DO NOTHING}; {@code true} if this call inserted the row. */
    boolean insertIfAbsent(LoanCharge charge);

    /** The loan's row under {@code PESSIMISTIC_WRITE}. */
    Optional<LoanCharge> findForUpdate(UUID loanId);

    void save(LoanCharge charge);

    /** Plain read: every replicated loan of the player (the settlement sums the charged ones). */
    List<LoanCharge> findByPlayer(PlayerId playerId);
}
