package com.airlinemanager.progression.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.util.List;
import java.util.Optional;

/**
 * Stars from the seven-day average structural profit (round 9 brief, A; source: stars follow the average and are
 * lost when it falls; thresholds ours, {@code app.progression.star-thresholds}): the highest level whose threshold
 * is at most the average, else 0. No hysteresis.
 */
public final class StarRules {

    public static final String INVALID = "progression.invalid_star_rules";
    public static final int MAX_STARS = 10;

    private final List<Long> thresholds;

    /** @param thresholds CASH per day for 1..10 stars, strictly increasing and positive */
    public StarRules(List<Long> thresholds) {
        Preconditions.requireNonNull(thresholds, INVALID, "thresholds are required");
        Preconditions.require(thresholds.size() == MAX_STARS, INVALID, "ten thresholds are required");
        for (int i = 0; i < thresholds.size(); i++) {
            Preconditions.require(thresholds.get(i) != null && thresholds.get(i) > 0
                    && (i == 0 || thresholds.get(i) > thresholds.get(i - 1)), INVALID,
                    "thresholds are positive and strictly increasing");
        }
        this.thresholds = List.copyOf(thresholds);
    }

    /** The brief's numbers: 5,000 to 3,000,000. */
    public static StarRules defaults() {
        return new StarRules(List.of(5_000L, 20_000L, 50_000L, 100_000L, 200_000L, 400_000L, 750_000L, 1_250_000L,
                2_000_000L, 3_000_000L));
    }

    public int starsFor(long sevenDayAverage) {
        int stars = 0;
        for (int i = 0; i < thresholds.size(); i++) {
            if (thresholds.get(i) <= sevenDayAverage) {
                stars = i + 1;
            }
        }
        return stars;
    }

    /** The next level above {@code stars} and its threshold; empty at the top. */
    public Optional<NextStar> next(int stars) {
        if (stars >= MAX_STARS) {
            return Optional.empty();
        }
        int level = Math.max(0, stars) + 1;
        return Optional.of(new NextStar(level, thresholds.get(level - 1)));
    }

    public List<Long> thresholds() {
        return thresholds;
    }

    /** The next star level and the average it needs. */
    public record NextStar(int stars, long threshold) {
    }
}
