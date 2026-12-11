package com.airlinemanager.homeview.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Duration;
import java.time.Instant;

/**
 * This service's copy of the World context's clock settings, from {@code world.GameWorldStarted}.
 * Game time is never stored: it is computed at read time with the published formula
 * {@code gameEpoch + (realNow - startedAt) × speed}.
 *
 * @param eventAt {@code occurredAt} of the event these settings came from (order tolerance)
 */
public record GameClock(Instant gameEpoch, Instant startedAt, int speed, Instant eventAt) {

    public static final String INVALID = "home.invalid_game_clock";

    public GameClock {
        Preconditions.requireNonNull(gameEpoch, INVALID, "gameEpoch is required");
        Preconditions.requireNonNull(startedAt, INVALID, "startedAt is required");
        Preconditions.require(speed >= 1, INVALID, "speed must be at least 1");
        Preconditions.requireNonNull(eventAt, INVALID, "eventAt is required");
    }

    /** Game time at the real instant {@code realNow}; before the start the clock stands at the epoch. */
    public GameTime timeAt(Instant realNow) {
        Preconditions.requireNonNull(realNow, INVALID, "realNow is required");
        if (!realNow.isAfter(startedAt)) {
            return new GameTime(gameEpoch, speed);
        }
        return new GameTime(gameEpoch.plus(Duration.between(startedAt, realNow).multipliedBy(speed)), speed);
    }

    /** Settings from an event that occurred before the one these came from are stale. */
    public boolean isNewerThan(Instant occurredAt) {
        return occurredAt.isBefore(eventAt);
    }
}
