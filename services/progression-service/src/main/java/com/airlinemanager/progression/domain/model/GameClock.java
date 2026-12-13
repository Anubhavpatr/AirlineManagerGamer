package com.airlinemanager.progression.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

/**
 * Progression's copy of the World context's clock settings, from {@code world.GameWorldStarted}
 * (ADR 0005): game time = {@code gameEpoch + (realNow − startedAt) × speed}; before the start the
 * clock stands at the epoch. Until the event has arrived the clock is {@link #notStarted()}: game
 * time stands at 1970-01-01 and no loan comes due.
 *
 * @param eventAt {@code occurredAt} of the event these settings came from (order tolerance)
 */
public record GameClock(Instant gameEpoch, Instant startedAt, int speed, Instant eventAt) {

    public static final String INVALID = "progression.invalid_game_clock";
    private static final GameClock NOT_STARTED = new GameClock(Instant.EPOCH, Instant.MAX, 1, Instant.EPOCH);

    public GameClock {
        Preconditions.requireNonNull(gameEpoch, INVALID, "gameEpoch is required");
        Preconditions.requireNonNull(startedAt, INVALID, "startedAt is required");
        Preconditions.require(speed >= 1, INVALID, "speed must be at least 1");
        Preconditions.requireNonNull(eventAt, INVALID, "eventAt is required");
    }

    public static GameClock notStarted() {
        return NOT_STARTED;
    }

    public boolean isStarted() {
        return !startedAt.equals(Instant.MAX);
    }

    /** The game instant at real instant {@code real}. */
    public Instant gameTimeAt(Instant real) {
        Preconditions.requireNonNull(real, INVALID, "real time is required");
        if (!isStarted() || !real.isAfter(startedAt)) {
            return gameEpoch;
        }
        return gameEpoch.plus(Duration.between(startedAt, real).multipliedBy(speed));
    }

    /** Settings from an event that occurred before the one these came from are stale. */
    public boolean isNewerThan(Instant occurredAt) {
        return occurredAt.isBefore(eventAt);
    }

    /** The game day (UTC date of game time) at real instant {@code real}: the day whose bank rates apply. */
    public LocalDate gameDayAt(Instant real) {
        return LocalDate.ofInstant(gameTimeAt(real), ZoneOffset.UTC);
    }
}
