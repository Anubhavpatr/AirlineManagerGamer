package com.airlinemanager.staff.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Instant;

/**
 * Staff's replica row of a player's research perks (round 13, V3; not an aggregate): the totals and the newest
 * {@code completedAt} applied.
 */
public record ResearchPerkRecord(PlayerId playerId, ResearchPerks perks, Instant updatedAt) {

    public ResearchPerkRecord {
        Preconditions.requireNonNull(playerId, ResearchPerks.INVALID, "playerId is required");
        Preconditions.requireNonNull(perks, ResearchPerks.INVALID, "perks are required");
        Preconditions.requireNonNull(updatedAt, ResearchPerks.INVALID, "updatedAt is required");
    }

    /** This row with {@code other}'s larger totals; {@code this} when no total grows (an older or repeated event). */
    public ResearchPerkRecord merge(ResearchPerkRecord other) {
        ResearchPerks merged = perks.merge(other.perks());
        if (merged.equals(perks)) {
            return this;
        }
        return new ResearchPerkRecord(playerId, merged,
                other.updatedAt().isAfter(updatedAt) ? other.updatedAt() : updatedAt);
    }
}
