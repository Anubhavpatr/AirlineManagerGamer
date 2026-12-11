package com.airlinemanager.world.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * Yearly passengers needed for 2, 3, 4 and 5 traffic stars; below the first threshold an airport
 * has 1 star. Thresholds are positive and strictly increasing. The defaults (ADR 0014) give: below
 * 5 M = 1, below 15 M = 2, below 30 M = 3, below 60 M = 4, otherwise 5. Configurable.
 */
public record TrafficStarsRule(long twoStarsFrom, long threeStarsFrom, long fourStarsFrom, long fiveStarsFrom) {

    public static final String INVALID = "world.invalid_traffic_stars_rule";
    public static final TrafficStarsRule DEFAULT =
            new TrafficStarsRule(5_000_000L, 15_000_000L, 30_000_000L, 60_000_000L);

    public TrafficStarsRule {
        Preconditions.require(twoStarsFrom > 0, INVALID, "Thresholds must be positive");
        Preconditions.require(twoStarsFrom < threeStarsFrom && threeStarsFrom < fourStarsFrom
                && fourStarsFrom < fiveStarsFrom, INVALID, "Thresholds must be strictly increasing");
    }

    /** One star plus one for every threshold the airport's yearly passengers meet. */
    public TrafficStars starsFor(AnnualPassengers passengers) {
        Preconditions.requireNonNull(passengers, INVALID, "Passengers are required");
        long p = passengers.value();
        int stars = 1;
        for (long threshold : new long[] {twoStarsFrom, threeStarsFrom, fourStarsFrom, fiveStarsFrom}) {
            if (p >= threshold) {
                stars++;
            }
        }
        return new TrafficStars(stars);
    }
}
