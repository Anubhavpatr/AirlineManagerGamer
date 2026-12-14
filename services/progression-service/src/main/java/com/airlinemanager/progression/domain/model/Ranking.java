package com.airlinemanager.progression.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * The ranking of one game day (round 9 brief, A; ours): by the seven-day average ending at that day, highest
 * first; ties broken by more stars, then the earlier first stored day, then {@code playerId}; positions are
 * dense (1, 2, 3 … with no gaps: the tie-breaks make every position distinct).
 */
public final class Ranking {

    public static final String INVALID = "progression.invalid_ranking";

    static final Comparator<RankingCandidate> ORDER = Comparator
            .comparingLong(RankingCandidate::sevenDayAverage).reversed()
            .thenComparing(Comparator.comparingInt(RankingCandidate::stars).reversed())
            .thenComparing(RankingCandidate::firstDay, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(c -> c.playerId().value());

    private Ranking() {
    }

    /**
     * @param previousPositions positions of the snapshot of {@code gameDay − 1} (empty when there is none)
     */
    public static List<RankingEntry> rank(LocalDate gameDay, Collection<RankingCandidate> candidates,
                                          Map<PlayerId, Integer> previousPositions) {
        Preconditions.requireNonNull(gameDay, INVALID, "gameDay is required");
        Preconditions.requireNonNull(candidates, INVALID, "candidates are required");
        List<RankingCandidate> sorted = new ArrayList<>(candidates);
        sorted.sort(ORDER);
        List<RankingEntry> entries = new ArrayList<>(sorted.size());
        int position = 0;
        for (RankingCandidate c : sorted) {
            position++;
            entries.add(new RankingEntry(gameDay, c.playerId(), position, previousPositions.get(c.playerId()),
                    c.sevenDayAverage(), c.stars(), Tier.of(c.stars())));
        }
        return List.copyOf(entries);
    }
}
