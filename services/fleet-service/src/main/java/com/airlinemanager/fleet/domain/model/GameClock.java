package com.airlinemanager.fleet.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Duration;
import java.time.Instant;

/**
 * Fleet's copy of the World context's clock settings, from {@code world.GameWorldStarted}
 * (ADR 0005): game time = {@code gameEpoch + (realNow - startedAt) × speed}; before the start the
 * clock stands at the epoch. Until the event has arrived the clock is {@link #notStarted()} and no
 * game time passes.
 *
 * @param eventAt {@code occurredAt} of the event these settings came from (order tolerance)
 */
public record GameClock(Instant gameEpoch, Instant startedAt, int speed, Instant eventAt) {

    public static final String INVALID = "fleet.invalid_game_clock";
    private static final GameClock NOT_STARTED = new GameClock(Instant.EPOCH, Instant.MAX, 1, Instant.EPOCH);

    public GameClock {
        Preconditions.requireNonNull(gameEpoch, INVALID, "gameEpoch is required");
        Preconditions.requireNonNull(startedAt, INVALID, "startedAt is required");
        Preconditions.require(speed >= 1, INVALID, "speed must be at least 1");
        Preconditions.requireNonNull(eventAt, INVALID, "eventAt is required");
    }

    /** No {@code GameWorldStarted} seen yet: the clock never moves. */
    public static GameClock notStarted() {
        return NOT_STARTED;
    }

    /**
     * Game time that passes between two real instants: the difference of the two game times, i.e.
     * {@code (max(to, startedAt) - max(from, startedAt)) × speed}; zero if {@code to} is not after {@code from}.
     */
    public Duration gameDurationBetween(Instant realFrom, Instant realTo) {
        Preconditions.requireNonNull(realFrom, INVALID, "realFrom is required");
        Preconditions.requireNonNull(realTo, INVALID, "realTo is required");
        Instant from = realFrom.isAfter(startedAt) ? realFrom : startedAt;
        Instant to = realTo.isAfter(startedAt) ? realTo : startedAt;
        if (!to.isAfter(from)) {
            return Duration.ZERO;
        }
        return Duration.between(from, to).multipliedBy(speed);
    }

    /** Settings from an event that occurred before the one these came from are stale. */
    public boolean isNewerThan(Instant occurredAt) {
        return occurredAt.isBefore(eventAt);
    }
}
