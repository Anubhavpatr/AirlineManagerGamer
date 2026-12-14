package com.airlinemanager.progression.application.port.out;

import com.airlinemanager.progression.domain.model.CharacteristicPoints;
import com.airlinemanager.progression.domain.model.PlayerId;

import java.time.Instant;
import java.util.Optional;

/** Characteristic points and the research grants that filled them. */
public interface CharacteristicPointsRepository {

    Optional<CharacteristicPoints> findByIdForUpdate(PlayerId playerId);

    /** Advisory xact lock {@code progression.points:<playerId>} guarding the first insert. */
    void lockFirstInsert(PlayerId playerId);

    void save(CharacteristicPoints points);

    Optional<CharacteristicPoints> find(PlayerId playerId);

    /**
     * Records the grant of a research ({@code INSERT … ON CONFLICT DO NOTHING} on {@code (player_id,
     * research_id)}). @return {@code false} when this research already granted its points
     */
    boolean recordGrant(PlayerId playerId, String researchId, long points, Instant at);
}
