package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.operations.domain.exception.SpendingChangeCooldownException;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;

/**
 * One row of a player's spending level history (round 9 brief, B3): {@code level} applies from game day
 * {@code effectiveFrom} until the next row. {@code changedAtGame} is the game instant of the change; the
 * next change is allowed one cooldown (one game day) later. Starting level 0 (no row).
 */
public record SpendingChange(PlayerId playerId, LocalDate effectiveFrom, SpendingLevel level, Instant changedAtGame) {

    public static final String INVALID = "operations.invalid_spending_change";

    public SpendingChange {
        Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        Preconditions.requireNonNull(effectiveFrom, INVALID, "effectiveFrom is required");
        Preconditions.requireNonNull(level, INVALID, "level is required");
        Preconditions.requireNonNull(changedAtGame, INVALID, "changedAtGame is required");
    }

    /**
     * A change to {@code level} at game instant {@code gameNow}, applying from the next game day.
     *
     * @param newest the player's newest row (read under its lock), empty for the first change
     * @throws SpendingChangeCooldownException less than {@code cooldown} after the newest change
     */
    public static SpendingChange decide(PlayerId playerId, Optional<SpendingChange> newest, SpendingLevel level,
                                        Instant gameNow, Duration cooldown) {
        Preconditions.requireNonNull(gameNow, INVALID, "gameNow is required");
        Optional<Instant> changeableAt = changeableAt(newest, cooldown, gameNow);
        if (changeableAt.isPresent()) {
            throw new SpendingChangeCooldownException(changeableAt.get());
        }
        LocalDate from = GameCalendar.dayOf(gameNow).plusDays(1);
        return new SpendingChange(playerId, from, level, gameNow);
    }

    /** When the level can change again, or empty when it can change now. */
    public static Optional<Instant> changeableAt(Optional<SpendingChange> newest, Duration cooldown, Instant gameNow) {
        Preconditions.requireNonNull(cooldown, INVALID, "cooldown is required");
        return newest.map(n -> n.changedAtGame().plus(cooldown)).filter(at -> at.isAfter(gameNow));
    }
}
