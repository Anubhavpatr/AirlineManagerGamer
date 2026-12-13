package com.airlinemanager.progression.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.LocalDate;

/**
 * One recorded game day of a standing: its structural profit, and whether the result event carried
 * {@code structuralProfit} (round 9) or the value was derived from an older event's {@code profit} or
 * {@code −amount}.
 */
public record StandingDay(LocalDate gameDay, long structuralProfit, boolean structural) {

    public StandingDay {
        Preconditions.requireNonNull(gameDay, Standing.INVALID, "gameDay is required");
    }
}
