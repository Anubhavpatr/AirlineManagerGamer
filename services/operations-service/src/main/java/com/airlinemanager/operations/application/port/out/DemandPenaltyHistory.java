package com.airlinemanager.operations.application.port.out;

import com.airlinemanager.operations.domain.model.DemandPenaltyChange;
import com.airlinemanager.operations.domain.model.PlayerId;

import java.time.LocalDate;
import java.util.Optional;

/** {@code cargo_demand_penalty_history} (round 13, V8): the replica of cargo's passenger demand penalty. */
public interface DemandPenaltyHistory {

    /** {@code INSERT … ON CONFLICT DO NOTHING} on {@code (player_id, effective_from_game_day)}; {@code true} if inserted. */
    boolean insertIfAbsent(DemandPenaltyChange change);

    /** The player's row of {@code effectiveFrom} under {@code PESSIMISTIC_WRITE}. */
    Optional<DemandPenaltyChange> findForUpdate(PlayerId playerId, LocalDate effectiveFrom);

    /** Replaces the (locked) row of the same player and day. */
    void save(DemandPenaltyChange change);

    /** Plain read: the penalty in force on {@code day} (the newest row with {@code effectiveFrom <= day}, else 0). */
    int penaltyBpOn(PlayerId playerId, LocalDate day);
}
