package com.airlinemanager.fleet.domain.model;

/**
 * Game-design numbers for selling an aircraft to the market (ADR 0020, our own):
 * {@code value = floor(price × ageFactor(band) × (1 − wear% / 200))}, never below the parts value
 * {@code floor(price × 0.10)}. Computed exactly in whole numbers.
 */
public final class SaleRules {

    /** Age factor in percent for age bands 1..5. */
    private static final int[] AGE_FACTOR_PERCENT = {80, 70, 60, 50, 40};
    /** The parts value is price / this. */
    public static final int PARTS_DIVISOR = 10;

    private SaleRules() {
    }

    public static int ageFactorPercent(int ageBand) {
        if (ageBand < 1 || ageBand > WearRules.MAX_AGE_BAND) {
            throw new IllegalArgumentException("Age band must be between 1 and " + WearRules.MAX_AGE_BAND);
        }
        return AGE_FACTOR_PERCENT[ageBand - 1];
    }

    public static long partsValue(long price) {
        return Math.max(0, price) / PARTS_DIVISOR;
    }

    /** The quote for an aircraft bought at {@code price}, now in {@code ageBand} at {@code wearPercent}. */
    public static SaleQuote quote(long price, int ageBand, int wearPercent) {
        if (price <= 0) {
            throw new IllegalArgumentException("price must be positive");
        }
        int wear = Math.max(0, Math.min(WearRules.MAX_PERCENT, wearPercent));
        // price × factor/100 × (200 − wear)/200, floored once at the end.
        long raw = Math.multiplyExact(Math.multiplyExact(price, ageFactorPercent(ageBand)), 200L - wear) / 20_000L;
        long parts = partsValue(price);
        return new SaleQuote(Math.max(raw, parts), parts, ageBand, wear);
    }
}
