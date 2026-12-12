package com.airlinemanager.world.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.util.List;

/**
 * Yearly passengers needed for market sizes 2 to 10 (nine thresholds); below the first threshold
 * an airport has size 1. Thresholds are positive and strictly increasing. The defaults (ADR 0023,
 * ours: roughly the deciles of the seeded airports) are 1 M, 2.5 M, 5 M, 8 M, 14 M, 20 M, 29 M,
 * 41 M and 57 M. Configurable, like {@link TrafficStarsRule}.
 */
public record MarketSizeRule(List<Long> thresholds) {

    public static final String INVALID = "world.invalid_market_size_rule";
    public static final int THRESHOLDS = MarketSize.MAX - MarketSize.MIN;
    public static final MarketSizeRule DEFAULT = new MarketSizeRule(List.of(
            1_000_000L, 2_500_000L, 5_000_000L, 8_000_000L, 14_000_000L,
            20_000_000L, 29_000_000L, 41_000_000L, 57_000_000L));

    public MarketSizeRule {
        Preconditions.requireNonNull(thresholds, INVALID, "Thresholds are required");
        Preconditions.require(thresholds.size() == THRESHOLDS, INVALID,
                "Exactly " + THRESHOLDS + " thresholds are needed (sizes 2 to 10), were " + thresholds.size());
        Preconditions.require(thresholds.stream().allMatch(t -> t != null && t > 0), INVALID,
                "Thresholds must be positive");
        for (int i = 1; i < thresholds.size(); i++) {
            Preconditions.require(thresholds.get(i - 1) < thresholds.get(i), INVALID,
                    "Thresholds must be strictly increasing");
        }
        thresholds = List.copyOf(thresholds);
    }

    /** Size 1 plus one for every threshold the airport's yearly passengers meet. */
    public MarketSize sizeFor(AnnualPassengers passengers) {
        Preconditions.requireNonNull(passengers, INVALID, "Passengers are required");
        long p = passengers.value();
        int size = MarketSize.MIN;
        for (long threshold : thresholds) {
            if (p >= threshold) {
                size++;
            }
        }
        return new MarketSize(size);
    }
}
