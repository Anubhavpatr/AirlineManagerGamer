package com.airlinemanager.fleet.application.port.out;

import com.airlinemanager.fleet.domain.model.AircraftModelId;
import com.airlinemanager.fleet.domain.model.PlayerId;

import java.time.Instant;
import java.util.Set;

/**
 * Fleet's replica of the aircraft models each player has unlocked by research ({@code player_unlocked_model},
 * round 8, ADR 0028). Rows are only ever added.
 */
public interface ModelUnlocks {

    /** The models the player has unlocked (gated models only; open models are never stored). */
    Set<AircraftModelId> unlockedBy(PlayerId playerId);

    /**
     * Records the unlock unless it is already there ({@code INSERT … ON CONFLICT DO NOTHING}: a concurrent
     * duplicate inserts nothing and does not fail the transaction).
     *
     * @return {@code true} if a row was inserted
     */
    boolean unlock(PlayerId playerId, AircraftModelId modelId, String researchId, Instant unlockedAt);
}
