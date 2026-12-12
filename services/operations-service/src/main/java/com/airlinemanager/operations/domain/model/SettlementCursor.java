package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.LocalDate;

/**
 * A player's settlement position (ADR 0017): the last game day settled and the unpaid loss not yet
 * taken into a result. The work row of the settlement job, not an aggregate.
 */
public record SettlementCursor(PlayerId playerId, LocalDate lastSettledGameDay, long carriedLoss) {

    public static final String INVALID = "operations.invalid_settlement_cursor";

    public SettlementCursor {
        Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        Preconditions.requireNonNull(lastSettledGameDay, INVALID, "lastSettledGameDay is required");
        Preconditions.require(carriedLoss >= 0, INVALID, "carriedLoss must not be negative");
    }

    /** The first cursor of a player whose first route opened on {@code openingDay}: that day is the first settled. */
    public static SettlementCursor start(PlayerId playerId, LocalDate openingDay) {
        return new SettlementCursor(playerId, openingDay.minusDays(1), 0);
    }

    /** What to do next, given the last complete game day and the catch-up limit. */
    public SettlementStep nextStep(LocalDate lastCompleteDay, int catchUpDays) {
        Preconditions.require(catchUpDays >= 1, INVALID, "The catch-up limit is at least one day");
        if (!lastSettledGameDay.isBefore(lastCompleteDay)) {
            return new SettlementStep.NothingDue();
        }
        LocalDate oldestKept = lastCompleteDay.minusDays(catchUpDays - 1L);
        LocalDate next = lastSettledGameDay.plusDays(1);
        if (next.isBefore(oldestKept)) {
            return new SettlementStep.Skip(next, oldestKept.minusDays(1));
        }
        return new SettlementStep.Settle(next);
    }

    /** Days up to {@code lastSkipped} were skipped (the airline sat idle); the carried loss stays. */
    public SettlementCursor skippedThrough(LocalDate lastSkipped) {
        Preconditions.require(lastSkipped.isAfter(lastSettledGameDay), INVALID, "Skipping must move forward");
        return new SettlementCursor(playerId, lastSkipped, carriedLoss);
    }

    /** {@code day} was settled and took the carried loss into its result. */
    public SettlementCursor settled(LocalDate day) {
        Preconditions.require(day.equals(lastSettledGameDay.plusDays(1)), INVALID, "Days are settled in order");
        return new SettlementCursor(playerId, day, 0);
    }

    /** A day's loss was refused by the wallet: it is carried into the next settled day. */
    public SettlementCursor withUnpaidLoss(long amount) {
        Preconditions.require(amount > 0, INVALID, "An unpaid loss is positive");
        return new SettlementCursor(playerId, lastSettledGameDay, Math.addExact(carriedLoss, amount));
    }
}
