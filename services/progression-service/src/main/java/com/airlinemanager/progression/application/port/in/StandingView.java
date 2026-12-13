package com.airlinemanager.progression.application.port.in;

import com.airlinemanager.progression.domain.model.SevenDays;
import com.airlinemanager.progression.domain.model.StarRules;
import com.airlinemanager.progression.domain.model.Tier;

import java.time.LocalDate;
import java.util.List;

/**
 * {@code GET /api/progression/standing}: {@code days} = the seven days ending at {@code gameDay}, oldest first;
 * {@code gameDay null} and {@code days} empty before the first result; {@code next} empty at 10 stars.
 */
public record StandingView(int stars, Tier tier, long sevenDayAverage, LocalDate gameDay,
                           List<SevenDays.DayEntry> days, StarRules.NextStar next) {
}
