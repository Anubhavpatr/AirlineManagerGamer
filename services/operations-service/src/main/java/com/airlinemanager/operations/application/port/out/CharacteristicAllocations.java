package com.airlinemanager.operations.application.port.out;

import com.airlinemanager.operations.domain.model.Characteristic;
import com.airlinemanager.operations.domain.model.PlayerId;

import java.time.Instant;
import java.util.Map;

/**
 * {@code characteristic_allocation}: replica of progression's {@code CharacteristicPointsAllocated} totals
 * (round 9 brief, B4).
 */
public interface CharacteristicAllocations {

    /**
     * Stores {@code total} for the characteristic if it is larger than the stored one (a conditional upsert:
     * {@code INSERT … ON CONFLICT … DO UPDATE … WHERE total < EXCLUDED.total}).
     *
     * @return {@code true} if the row changed
     */
    boolean raise(PlayerId playerId, Characteristic characteristic, int total, Instant allocatedAt);

    /** Plain read: the allocated totals of the player (absent characteristics = 0). */
    Map<Characteristic, Integer> totals(PlayerId playerId);
}
