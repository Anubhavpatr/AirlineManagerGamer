package com.airlinemanager.homeview.application.port.out;

import com.airlinemanager.homeview.domain.model.HomeOperations;
import com.airlinemanager.homeview.domain.model.PlayerId;

import java.util.Optional;

/** The projected daily result, one row per player (ADR 0023). */
public interface HomeOperationsRepository {

    /** Empty if no daily result was projected for this player yet. */
    Optional<HomeOperations> findById(PlayerId playerId);

    /**
     * Pessimistic lock on one player's daily result, held until the transaction ends (ADR 0001).
     * The row may not exist yet, so the lock is an advisory lock on the player id.
     */
    void lockForProjection(PlayerId playerId);

    void save(HomeOperations operations);
}
