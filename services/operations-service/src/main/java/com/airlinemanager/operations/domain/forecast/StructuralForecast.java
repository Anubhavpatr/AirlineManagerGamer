package com.airlinemanager.operations.domain.forecast;

import com.airlinemanager.domaincore.Preconditions;

import java.time.LocalDate;
import java.util.List;

/**
 * The structural forecast of a player (brief M-c, ours): four days, {@code today − 1} ({@code ACTUAL} when that
 * day's result exists, else {@code ESTIMATE}), {@code today}, {@code today + 1} and {@code today + 8} (the day a
 * market loan taken today is judged on), all {@code ESTIMATE}. Before the game world starts there is no game day and
 * no day.
 */
public record StructuralForecast(LocalDate gameDay, List<ForecastDay> days) {

    /** The offsets from today, in order. */
    public static final List<Integer> DAY_OFFSETS = List.of(-1, 0, 1, 8);

    public StructuralForecast {
        days = List.copyOf(days);
        Preconditions.require(gameDay != null || days.isEmpty(), ForecastDay.INVALID, "no game day, no days");
    }

    public static StructuralForecast none() {
        return new StructuralForecast(null, List.of());
    }

    /** The four days of the forecast made on {@code today}, in order. */
    public static List<LocalDate> daysOf(LocalDate today) {
        Preconditions.requireNonNull(today, ForecastDay.INVALID, "today is required");
        return DAY_OFFSETS.stream().map(today::plusDays).toList();
    }
}
