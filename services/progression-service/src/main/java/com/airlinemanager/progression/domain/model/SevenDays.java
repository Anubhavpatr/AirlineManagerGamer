package com.airlinemanager.progression.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * The seven-day average (round 9 brief, A; ours): ending at {@code X} it is
 * {@code floorDiv(Σ structuralProfit of X−6..X, 7)}, a missing day counting 0. Derived, never stored.
 */
public final class SevenDays {

    public static final int DAYS = 7;

    private SevenDays() {
    }

    public static long averageEnding(Collection<StandingDay> days, LocalDate end) {
        Preconditions.requireNonNull(end, Standing.INVALID, "end is required");
        long sum = 0;
        for (StandingDay d : days) {
            if (!d.gameDay().isAfter(end) && d.gameDay().isAfter(end.minusDays(DAYS))) {
                sum = Math.addExact(sum, d.structuralProfit());
            }
        }
        return Math.floorDiv(sum, DAYS);
    }

    /** One entry per day of {@code end−6..end}, oldest first; a missing day is {@code 0, recorded false}. */
    public static List<DayEntry> window(Collection<StandingDay> days, LocalDate end) {
        List<DayEntry> entries = new ArrayList<>();
        for (int i = DAYS - 1; i >= 0; i--) {
            LocalDate day = end.minusDays(i);
            StandingDay found = days.stream().filter(d -> d.gameDay().equals(day)).findFirst().orElse(null);
            entries.add(found == null ? new DayEntry(day, 0, false) : new DayEntry(day, found.structuralProfit(), true));
        }
        return List.copyOf(entries);
    }

    /** One day of the window. */
    public record DayEntry(LocalDate gameDay, long structuralProfit, boolean recorded) {
    }
}
