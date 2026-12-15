package com.airlinemanager.banking.domain.model;

/**
 * Judges a forecast {@code f} against the actual structural profit {@code a} (brief M-a; source: profit above the
 * forecast is ignored, a shortfall lowers the rating and a small one less, a forecast far too low is not rewarded;
 * the bands are ours). Whole CASH, both may be negative; integer arithmetic in basis points, no rounding.
 *
 * <pre>
 * met       (a &gt;= f): gap = a − f, base = max(|a|, 10,000)
 *              gap × 10,000 &lt;= base × 1,000  → +4     (within 10 %)
 *              gap × 10,000 &lt;= base × 2,500  → +2     (within 25 %)
 *              else                         →  0     (far too low: not rewarded)
 * shortfall (a &lt; f):  gap = f − a, base = max(|f|, 10,000)
 *              gap × 10,000 &lt;= base × 500    → −2     (within 5 %)
 *              gap × 10,000 &lt;= base × 2,000  → −5     (within 20 %)
 *              else                         → −10
 * no result for the day                     → −10    (the worst shortfall)
 * </pre>
 */
public final class ForecastJudgement {

    public static final long BASE_FLOOR = 10_000;
    public static final long BP = 10_000;
    public static final long MET_CLOSE_BP = 1_000;
    public static final long MET_NEAR_BP = 2_500;
    public static final long SHORT_SMALL_BP = 500;
    public static final long SHORT_MEDIUM_BP = 2_000;
    public static final int MET_CLOSE = 4;
    public static final int MET_NEAR = 2;
    public static final int MET_FAR = 0;
    public static final int SHORT_SMALL = -2;
    public static final int SHORT_MEDIUM = -5;
    public static final int SHORT_LARGE = -10;
    /** The judgement of a forecast whose day has no result. */
    public static final int MISSING = SHORT_LARGE;

    private ForecastJudgement() {
    }

    /** The score change of forecast {@code f} against actual {@code a}. */
    public static int scoreChange(long f, long a) {
        requireRange(f);
        a = Math.max(-MarketRules.MAX_FORECAST_ABS, Math.min(MarketRules.MAX_FORECAST_ABS, a)); // never seen; keeps the long
        if (a >= f) {
            long gap = a - f;
            long base = Math.max(Math.abs(a), BASE_FLOOR);
            if (gap * BP <= base * MET_CLOSE_BP) {
                return MET_CLOSE;
            }
            return gap * BP <= base * MET_NEAR_BP ? MET_NEAR : MET_FAR;
        }
        long gap = f - a;
        long base = Math.max(Math.abs(f), BASE_FLOOR);
        if (gap * BP <= base * SHORT_SMALL_BP) {
            return SHORT_SMALL;
        }
        return gap * BP <= base * SHORT_MEDIUM_BP ? SHORT_MEDIUM : SHORT_LARGE;
    }

    /** {@code a} when the day had a result, else {@link #MISSING}. */
    public static int scoreChange(long f, Long actualOrNull) {
        return actualOrNull == null ? MISSING : scoreChange(f, actualOrNull.longValue());
    }

    /** |f| &lt;= 1e12 keeps {@code gap × 10,000} (gap &lt;= 2e12) far inside a long. */
    private static void requireRange(long f) {
        if (f > MarketRules.MAX_FORECAST_ABS || f < -MarketRules.MAX_FORECAST_ABS) {
            throw new com.airlinemanager.domaincore.InvariantViolationException(MarketForecast.INVALID,
                    "forecast is beyond " + MarketRules.MAX_FORECAST_ABS);
        }
    }
}
