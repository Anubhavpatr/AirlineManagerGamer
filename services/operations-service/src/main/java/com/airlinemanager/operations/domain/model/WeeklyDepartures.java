package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * An aircraft's weekly calendar as Fleet publishes it (ADR 0021): minutes of the week {@code 0..10079}
 * from Monday 00:00. Each departure is one round trip: both legs are counted on the game day it
 * departs (round 7 brief).
 *
 * @param minutes sorted ascending, each a minute of the week
 */
public record WeeklyDepartures(List<Integer> minutes) {

    public static final String INVALID = "operations.invalid_departures";

    public WeeklyDepartures {
        Preconditions.requireNonNull(minutes, INVALID, "departures are required");
        for (Integer m : minutes) {
            Preconditions.require(m != null && m >= 0 && m < GameCalendar.WEEK_MINUTES, INVALID,
                    "A departure is a minute of the week, 0 to " + (GameCalendar.WEEK_MINUTES - 1) + "; got " + m);
        }
        minutes = minutes.stream().sorted().toList();
    }

    public static WeeklyDepartures of(Collection<Integer> minutes) {
        return new WeeklyDepartures(minutes == null ? null : new ArrayList<>(minutes));
    }

    public int perWeek() {
        return minutes.size();
    }

    /** Departures on the weekday with index {@code weekday} (Monday = 0). */
    public int countOnWeekday(int weekday) {
        Preconditions.require(weekday >= 0 && weekday < 7, INVALID, "A weekday index is 0 to 6");
        int count = 0;
        for (int m : minutes) {
            if (m / GameCalendar.MINUTES_PER_DAY == weekday) {
                count++;
            }
        }
        return count;
    }

    /** The game instants of the departures that fly on {@code day}. */
    public List<Instant> instantsOn(LocalDate day) {
        int weekday = GameCalendar.weekdayIndex(day);
        Instant start = GameCalendar.startOf(day);
        List<Instant> instants = new ArrayList<>();
        for (int m : minutes) {
            if (m / GameCalendar.MINUTES_PER_DAY == weekday) {
                instants.add(start.plus(m % GameCalendar.MINUTES_PER_DAY, ChronoUnit.MINUTES));
            }
        }
        return instants;
    }
}
