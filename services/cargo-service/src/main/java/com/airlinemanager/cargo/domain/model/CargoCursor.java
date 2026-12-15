package com.airlinemanager.cargo.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.LocalDate;
import java.util.Optional;

/**
 * The next game day to settle for a player: the work row of the settlement job, created when research opens cargo.
 * Only the last complete game day is ever settled: a player further behind skips the days in between, which get no
 * row (ours).
 */
public record CargoCursor(PlayerId playerId, LocalDate nextGameDay) {

    public static final String INVALID = "cargo.invalid_cursor";

    public CargoCursor {
        Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        Preconditions.requireNonNull(nextGameDay, INVALID, "nextGameDay is required");
    }

    /** The day to settle now, or empty while {@code nextGameDay} is not complete. */
    public Optional<LocalDate> dueDay(LocalDate lastCompleteDay) {
        return nextGameDay.isAfter(lastCompleteDay) ? Optional.empty() : Optional.of(lastCompleteDay);
    }

    /** Days passed over when {@code day} is settled next (for the log). */
    public long skippedBefore(LocalDate day) {
        return Math.max(0, day.toEpochDay() - nextGameDay.toEpochDay());
    }

    public CargoCursor settled(LocalDate day) {
        Preconditions.require(!day.isBefore(nextGameDay), INVALID, "Days are settled in order");
        return new CargoCursor(playerId, day.plusDays(1));
    }
}
