package com.airlinemanager.operations.application.port.out;

import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.SpendingChange;
import com.airlinemanager.operations.domain.model.SpendingLevel;

import java.time.LocalDate;
import java.util.Optional;

/** {@code spending_level_history} (round 9 brief, B3). */
public interface SpendingLevels {

    /** The player's newest row under {@code PESSIMISTIC_WRITE}, or empty. */
    Optional<SpendingChange> findNewestForUpdate(PlayerId playerId);

    /** Advisory xact lock {@code operations.spending:<playerId>}: guards the player's first row. */
    void lockFirstChange(PlayerId playerId);

    /** Inserts a row; the PK {@code (player_id, effective_from_game_day)} is the backstop. */
    void insert(SpendingChange change);

    /** Plain read: the newest row, or empty (level 0). */
    Optional<SpendingChange> findNewest(PlayerId playerId);

    /** Plain read: the level in force on {@code day} (0 before the first row applies). */
    SpendingLevel levelOn(PlayerId playerId, LocalDate day);
}
