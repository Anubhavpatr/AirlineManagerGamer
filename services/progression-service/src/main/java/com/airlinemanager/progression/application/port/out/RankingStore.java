package com.airlinemanager.progression.application.port.out;

import com.airlinemanager.progression.domain.model.PlayerId;
import com.airlinemanager.progression.domain.model.RankingEntry;
import com.airlinemanager.progression.domain.model.Tier;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Ranking snapshots, their entries and the job's cursor. */
public interface RankingStore {

    /**
     * Claims the cursor row ({@code FOR UPDATE SKIP LOCKED}). @return empty when another transaction holds it;
     * else the claim, whose {@code lastBuilt} is empty before the first snapshot
     */
    Optional<CursorClaim> claimCursor();

    void advanceCursor(LocalDate builtDay, Instant now);

    boolean snapshotExists(LocalDate gameDay);

    /** Inserts the snapshot (primary key {@code game_day}: the backstop) and its entries, unpublished. */
    void saveSnapshot(LocalDate gameDay, List<RankingEntry> entries, Instant now);

    /** Positions of the snapshot of {@code gameDay} (empty when there is none). */
    Map<PlayerId, Integer> positions(LocalDate gameDay);

    /** Unpublished entries, oldest day and best position first, {@code FOR UPDATE SKIP LOCKED}, at most {@code limit}. */
    List<Publishable> claimUnpublished(int limit);

    void markPublished(List<RankingEntry> entries);

    Optional<LocalDate> latestSnapshotDay();

    /** Entries of a snapshot by position, optionally of one tier. */
    List<RankingEntry> page(LocalDate gameDay, Optional<Tier> tier, int offset, int limit);

    int count(LocalDate gameDay, Optional<Tier> tier);

    Optional<RankingEntry> entryOf(LocalDate gameDay, PlayerId playerId);

    /** The claimed cursor. */
    record CursorClaim(Optional<LocalDate> lastBuilt) {
    }

    /** An unpublished entry and the size of its snapshot. */
    record Publishable(RankingEntry entry, int players) {
    }
}
