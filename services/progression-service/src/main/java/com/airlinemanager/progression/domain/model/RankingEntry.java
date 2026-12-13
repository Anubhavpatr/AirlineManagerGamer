package com.airlinemanager.progression.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import com.airlinemanager.progression.domain.event.RankRecorded;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** One line of a ranking snapshot. {@code previousPosition} is {@code null} when unranked the day before. */
public record RankingEntry(LocalDate gameDay, PlayerId playerId, int position, Integer previousPosition,
                           long sevenDayAverage, int stars, Tier tier) {

    public RankingEntry {
        Preconditions.requireNonNull(gameDay, Ranking.INVALID, "gameDay is required");
        Preconditions.requireNonNull(playerId, Ranking.INVALID, "playerId is required");
        Preconditions.require(position >= 1, Ranking.INVALID, "positions start at 1");
        Preconditions.requireNonNull(tier, Ranking.INVALID, "tier is required");
    }

    /** {@code RankRecorded} for this line of a snapshot of {@code players} players. */
    public RankRecorded recorded(int players, Instant now) {
        Preconditions.require(players >= position, Ranking.INVALID, "a snapshot holds its positions");
        return new RankRecorded(UUID.randomUUID(), now, playerId, gameDay, position, previousPosition, players,
                sevenDayAverage, stars, tier);
    }
}
