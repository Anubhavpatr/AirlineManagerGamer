package com.airlinemanager.operations.domain.model;

import java.math.BigDecimal;
import java.util.List;

/**
 * What a route earns per average game day with a given supply and fares (the market view, and the
 * result of a simulation). Computed by {@link MarketEstimator} over the seven weekdays.
 *
 * @param demandPerDay         daily demand each way at {@code fares}
 * @param offeredSeatsPerDay   seats each way per day, weekly / 7 rounded down
 * @param loadFactor           weekly carried / weekly offered, 0..1, 4 decimals (0 when nothing is offered)
 * @param estimatedDailyProfit weekly profit / 7, rounded down
 */
public record MarketEstimate(Fares fares, Fares referenceFares, PerClass<Long> demandPerDay,
                             PerClass<Long> offeredSeatsPerDay, PerClass<BigDecimal> loadFactor,
                             long estimatedDailyProfit, List<AircraftEstimate> aircraft) {

    public MarketEstimate {
        aircraft = List.copyOf(aircraft);
    }

    /** One aircraft's departures a week and its share of the daily profit. */
    public record AircraftEstimate(AircraftId aircraftId, int departuresPerWeek, long estimatedDailyProfit) {
    }
}
