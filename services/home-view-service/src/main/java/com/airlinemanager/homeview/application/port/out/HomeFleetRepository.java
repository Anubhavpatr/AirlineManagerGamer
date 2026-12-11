package com.airlinemanager.homeview.application.port.out;

import com.airlinemanager.homeview.domain.model.HomeFleet;
import com.airlinemanager.homeview.domain.model.PlayerId;

import java.util.Optional;

/** The projected fleet counters, one row per player. */
public interface HomeFleetRepository {

    /** Empty if no fleet event was projected for this player yet. */
    Optional<HomeFleet> findById(PlayerId playerId);

    /**
     * Pessimistic lock on one player's fleet counters, held until the transaction ends (ADR 0001).
     * The row may not exist yet, so the lock is an advisory lock on the player id.
     */
    void lockForProjection(PlayerId playerId);

    void save(HomeFleet fleet);
}
