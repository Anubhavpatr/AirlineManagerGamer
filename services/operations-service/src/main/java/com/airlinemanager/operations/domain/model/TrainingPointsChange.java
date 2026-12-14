package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * One row of Operations' replica of the staff training points {@code T[c]} (round 12 brief T-f, ADR 0041; not an
 * aggregate), from {@code staff.TrainingPointsChanged} v1: the six points apply from {@code effectiveFrom} (the game
 * day after the change) until the player's next row. For the same day the newer {@code changedAt} wins.
 */
public record TrainingPointsChange(PlayerId playerId, LocalDate effectiveFrom, Map<Characteristic, Integer> points,
                                   Instant changedAt) {

    public static final String INVALID = "operations.invalid_training_points";

    public TrainingPointsChange {
        Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        Preconditions.requireNonNull(effectiveFrom, INVALID, "effectiveFrom is required");
        Preconditions.requireNonNull(points, INVALID, "points are required");
        Preconditions.requireNonNull(changedAt, INVALID, "changedAt is required");
        EnumMap<Characteristic, Integer> copy = new EnumMap<>(Characteristic.class);
        for (Characteristic c : Characteristic.values()) {
            Integer v = points.get(c);
            Preconditions.require(v != null && v >= 0, INVALID, c + " points must be present and not negative");
            copy.put(c, v);
        }
        points = Collections.unmodifiableMap(copy);
    }

    /** The day a change made at game instant {@code changedAtGame} applies from: the next game day. */
    public static LocalDate effectiveFrom(Instant changedAtGame) {
        return GameCalendar.dayOf(changedAtGame).plusDays(1);
    }

    /** Whether {@code other} (same player and day) should replace this row: only a newer change does. */
    public boolean isReplacedBy(TrainingPointsChange other) {
        return other.changedAt().isAfter(changedAt);
    }

    /** Every characteristic at 0 (no training row yet). */
    public static Map<Characteristic, Integer> none() {
        EnumMap<Characteristic, Integer> zero = new EnumMap<>(Characteristic.class);
        for (Characteristic c : Characteristic.values()) {
            zero.put(c, 0);
        }
        return Collections.unmodifiableMap(zero);
    }
}
