package com.airlinemanager.banking.domain.model;

/**
 * The seven credit ratings, worst to best (brief M-a; source: the ends C and AAA, airline-wide, every bank;
 * the steps between, the capacities and the rate adjustments are ours). The index is {@code floor(score / 10)}.
 *
 * <pre>
 * rating   C      B        BB       BBB        A          AA         AAA
 * capacity 0      250,000  500,000  1,000,000  1,500,000  2,500,000  4,000,000   (market principal outstanding)
 * adjust   —      +200 bp  +100 bp  0          −50 bp     −100 bp    −150 bp     (on the bank's rate for the term)
 * </pre>
 *
 * {@code C} has no capacity, so its adjustment is never applied; it is set to {@code +200} like {@code B} only
 * so that a quote can be shown (ours).
 */
public enum Rating {
    C(0, 200),
    B(250_000, 200),
    BB(500_000, 100),
    BBB(1_000_000, 0),
    A(1_500_000, -50),
    AA(2_500_000, -100),
    AAA(4_000_000, -150);

    /** A score spans ten points per rating. */
    public static final int POINTS_PER_RATING = 10;

    private final long marketCapacity;
    private final int rateAdjustmentBp;

    Rating(long marketCapacity, int rateAdjustmentBp) {
        this.marketCapacity = marketCapacity;
        this.rateAdjustmentBp = rateAdjustmentBp;
    }

    /** The rating of {@code score} (0..69): {@code values()[floor(score / 10)]}. */
    public static Rating ofScore(int score) {
        CreditRating.requireScore(score);
        return values()[score / POINTS_PER_RATING];
    }

    /** The market principal a player of this rating may owe over all banks at once. */
    public long marketCapacity() {
        return marketCapacity;
    }

    /** Added to the bank's rate for the term of a market loan (then floored, {@link MarketRules#MIN_RATE_BP}). */
    public int rateAdjustmentBp() {
        return rateAdjustmentBp;
    }

    /** The lowest score of this rating ({@code ratingFloor}). */
    public int floorScore() {
        return ordinal() * POINTS_PER_RATING;
    }

    /** The score where the next rating starts; {@code null} at {@code AAA} ({@code nextRatingAt}). */
    public Integer nextRatingAt() {
        return this == AAA ? null : (ordinal() + 1) * POINTS_PER_RATING;
    }
}
