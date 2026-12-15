package com.airlinemanager.staff.application.port.out;

import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.ResearchPerkRecord;
import com.airlinemanager.staff.domain.model.ResearchPerks;

import java.util.Optional;

/** {@code research_perk} (round 13, V3): the player's staff perks from research. */
public interface ResearchPerkRepository {

    /** {@code INSERT … ON CONFLICT DO NOTHING} on {@code player_id}; {@code true} if this call inserted it. */
    boolean insertIfAbsent(ResearchPerkRecord row);

    /** The player's row under {@code PESSIMISTIC_WRITE}. */
    Optional<ResearchPerkRecord> findForUpdate(PlayerId playerId);

    /** Replaces the (locked) row. */
    void save(ResearchPerkRecord row);

    /** Plain read; {@link ResearchPerks#NONE} without a row. */
    ResearchPerks perksOf(PlayerId playerId);
}
