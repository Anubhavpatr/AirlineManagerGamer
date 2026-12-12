package com.airlinemanager.research.domain.model;

import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.research.domain.event.BudgetCreditRequested;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

/**
 * The budget job's work row of a player ({@code research_cursor}): the last game day whose budget was
 * credited, or none yet. Days are credited oldest first up to and including today; when more than
 * {@code catchUpDays} are due, the older ones are skipped, so at most {@code catchUpDays} are caught up.
 */
public record ResearchCursor(PlayerId playerId, LocalDate lastCreditedGameDay) {

    public static final String INVALID = "research.invalid_cursor";

    public ResearchCursor {
        Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
    }

    /** A new cursor: nothing credited; the first credit is the game day the job first sees. */
    public static ResearchCursor fresh(PlayerId playerId) {
        return new ResearchCursor(playerId, null);
    }

    public Optional<LocalDate> lastCredited() {
        return Optional.ofNullable(lastCreditedGameDay);
    }

    public BudgetStep nextStep(LocalDate today, int catchUpDays) {
        Preconditions.requireNonNull(today, INVALID, "today is required");
        Preconditions.require(catchUpDays >= 1, INVALID, "The catch-up limit is at least one game day");
        if (lastCreditedGameDay == null) {
            return new BudgetStep.Credit(today);
        }
        if (!lastCreditedGameDay.isBefore(today)) {
            return new BudgetStep.NothingDue();
        }
        long due = ChronoUnit.DAYS.between(lastCreditedGameDay, today);
        if (due > catchUpDays) {
            return new BudgetStep.Skip(lastCreditedGameDay.plusDays(1), today.minusDays(catchUpDays));
        }
        return new BudgetStep.Credit(lastCreditedGameDay.plusDays(1));
    }

    public ResearchCursor skippedThrough(LocalDate day) {
        requireAfterLast(day);
        return new ResearchCursor(playerId, day);
    }

    /** Credits {@code day}: the new cursor and the wallet request ({@code research.budget}). */
    public Credited credit(LocalDate day, long amount, Instant now) {
        requireAfterLast(day);
        Preconditions.require(amount > 0, INVALID, "A budget is more than nothing");
        BudgetCreditRequested event = new BudgetCreditRequested(UUID.randomUUID(), now, playerId, day,
                ResearchRequestIds.budget(playerId, day), amount);
        return new Credited(new ResearchCursor(playerId, day), event);
    }

    private void requireAfterLast(LocalDate day) {
        Preconditions.requireNonNull(day, INVALID, "day is required");
        Preconditions.require(lastCreditedGameDay == null || day.isAfter(lastCreditedGameDay), INVALID,
                "The cursor only moves forward");
    }

    /** The result of {@link #credit}. */
    public record Credited(ResearchCursor cursor, BudgetCreditRequested request) {
    }
}
