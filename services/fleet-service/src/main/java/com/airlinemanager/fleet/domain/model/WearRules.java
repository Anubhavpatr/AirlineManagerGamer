package com.airlinemanager.fleet.domain.model;

/**
 * Game-design numbers for wear and age (ADR 0011). Wear is counted in basis points
 * (1 % = {@value #BASIS_POINTS_PER_PERCENT}) so all maths stays in whole numbers.
 */
public final class WearRules {

    public static final int BASIS_POINTS_PER_PERCENT = 100;
    /** At or above this wear an aircraft cannot take off: it cannot be assigned and loses its assignment. */
    public static final int TAKE_OFF_LIMIT_PERCENT = 80;
    /** A check is allowed only above this wear. */
    public static final int CHECK_THRESHOLD_PERCENT = 10;
    public static final int MAX_PERCENT = 100;
    /** One age band per this many game days since delivery or the last Check D. */
    public static final int DAYS_PER_AGE_BAND = 30;
    public static final int MAX_AGE_BAND = 5;

    /** Wear per flown game hour, in basis points (10 = 0.10 %), for age bands 1..5. */
    private static final int[] RATE_BP_PER_HOUR = {10, 12, 15, 20, 25};

    private WearRules() {
    }

    public static int rateBasisPointsPerHour(int ageBand) {
        if (ageBand < 1 || ageBand > MAX_AGE_BAND) {
            throw new IllegalArgumentException("Age band must be between 1 and " + MAX_AGE_BAND);
        }
        return RATE_BP_PER_HOUR[ageBand - 1];
    }

    /** {@code min(5, 1 + floor(days / 30))}. */
    public static int ageBand(long gameDays) {
        return (int) Math.min(MAX_AGE_BAND, 1 + Math.max(0, gameDays) / DAYS_PER_AGE_BAND);
    }

    /** Wear in basis points after {@code flownMinutes} at the rate of {@code ageBand}, capped at 100 %. */
    public static long wearBasisPoints(long flownMinutes, int ageBand) {
        long bp = Math.multiplyExact(Math.max(0, flownMinutes), rateBasisPointsPerHour(ageBand)) / 60;
        return Math.min(bp, (long) MAX_PERCENT * BASIS_POINTS_PER_PERCENT);
    }
}
