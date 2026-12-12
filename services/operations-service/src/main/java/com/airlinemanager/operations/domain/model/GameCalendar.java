package com.airlinemanager.operations.domain.model;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

/**
 * Game days (ADR 0017). Game time is UTC; a game day is the UTC date of a game instant. The weekly
 * calendar (ADR 0021) counts minutes from Monday 00:00, so a departure at minute {@code m} of the
 * week flies on the day with weekday index {@code m / 1440} (Monday = 0).
 */
public final class GameCalendar {

    public static final int MINUTES_PER_DAY = 1440;
    public static final int WEEK_MINUTES = 7 * MINUTES_PER_DAY;

    private GameCalendar() {
    }

    public static LocalDate dayOf(Instant gameInstant) {
        return LocalDate.ofInstant(gameInstant, ZoneOffset.UTC);
    }

    /** Game instant at 00:00 of {@code day}. */
    public static Instant startOf(LocalDate day) {
        return day.atStartOfDay(ZoneOffset.UTC).toInstant();
    }

    /** Monday = 0 … Sunday = 6. */
    public static int weekdayIndex(LocalDate day) {
        return day.getDayOfWeek().getValue() - 1;
    }
}
