package com.airlinemanager.operations.application.port.out;

import com.airlinemanager.operations.domain.model.Characteristic;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.TrainingPointsChange;

import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;

/** {@code training_points_history} (round 12, V7): the replica of staff's training points {@code T[c]}. */
public interface TrainingPointsHistory {

    /** {@code INSERT … ON CONFLICT DO NOTHING} on {@code (player_id, effective_from_game_day)}; {@code true} if inserted. */
    boolean insertIfAbsent(TrainingPointsChange change);

    /** The player's row of {@code effectiveFrom} under {@code PESSIMISTIC_WRITE}. */
    Optional<TrainingPointsChange> findForUpdate(PlayerId playerId, LocalDate effectiveFrom);

    /** Replaces the (locked) row of the same player and day. */
    void save(TrainingPointsChange change);

    /** Plain read: {@code T[c]} in force on {@code day} (the newest row with {@code effectiveFrom <= day}; all six, 0 without a row). */
    Map<Characteristic, Integer> pointsOn(PlayerId playerId, LocalDate day);
}
