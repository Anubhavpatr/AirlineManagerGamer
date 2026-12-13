package com.airlinemanager.progression.domain.model;

import java.time.LocalDate;
import java.util.Optional;

/**
 * Which day the ranking job builds next (round 9 brief, A; ours): after game midnight the day {@code D} that ended
 * (yesterday) is due; at most one day is caught up, so when the cursor is behind by more than one day the next
 * day built is {@code D − 1} and older days are skipped.
 */
public final class RankingCursor {

    private RankingCursor() {
    }

    /**
     * @param lastBuilt the newest snapshot day built (empty before the first)
     * @param today     the current game day
     * @return the day to build next, or empty when {@code today − 1} is built
     */
    public static Optional<LocalDate> nextDay(Optional<LocalDate> lastBuilt, LocalDate today) {
        LocalDate ended = today.minusDays(1);
        if (lastBuilt.isEmpty()) {
            return Optional.of(ended);
        }
        if (!lastBuilt.get().isBefore(ended)) {
            return Optional.empty();
        }
        LocalDate next = lastBuilt.get().plusDays(1);
        LocalDate earliest = ended.minusDays(1);
        return Optional.of(next.isBefore(earliest) ? earliest : next);
    }

    /** Days skipped when building {@code next} after {@code lastBuilt} (for the log). */
    public static long skipped(Optional<LocalDate> lastBuilt, LocalDate next) {
        return lastBuilt.map(last -> Math.max(0, next.toEpochDay() - last.toEpochDay() - 1)).orElse(0L);
    }
}
