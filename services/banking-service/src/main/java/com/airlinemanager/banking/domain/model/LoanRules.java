package com.airlinemanager.banking.domain.model;

import java.time.Duration;

/**
 * The fixed numbers of the loan game (brief section B; all ours unless marked). Kept in one place so
 * the ADR (0027) and the code cannot drift apart.
 */
public final class LoanRules {

    /** Smallest principal. */
    public static final long MIN_PRINCIPAL = 10_000;
    /** (source: a longer period raises the rate) Surcharge per week of term beyond {@link #SURCHARGE_FREE_WEEKS}. */
    public static final int TERM_SURCHARGE_BP_PER_WEEK = 20;
    public static final int SURCHARGE_FREE_WEEKS = 4;
    /** The loan rate never exceeds the bank's band maximum plus this. */
    public static final int RATE_CAP_ABOVE_MAX_BP = 400;
    /** A refused installment adds this share of the installment to the remainder. */
    public static final int MISSED_PENALTY_PERCENT = 5;
    /** The third refused installment in a row defaults the loan. */
    public static final int MAX_CONSECUTIVE_MISSES = 3;
    /** A disbursement credit with no answer is re-sent (same request id) at most this many times. */
    public static final int MAX_DISBURSEMENT_RESENDS = 5;
    /** Basis points per unit. */
    public static final long BP = 10_000;
    public static final long WEEKS_PER_YEAR = 52;

    /** A game week: 10,080 game minutes. */
    public static final Duration GAME_WEEK = Duration.ofMinutes(10_080);
    /** A game day: 1,440 game minutes (a missed installment is retried one game day later). */
    public static final Duration GAME_DAY = Duration.ofMinutes(1_440);

    private LoanRules() {
    }

    /** {@code ceil(amount / weeks)}: the weekly payment of {@code amount} over {@code weeks} (at least 1 week). */
    public static long weeklyPayment(long amount, int weeks) {
        if (weeks < 1) {
            throw new IllegalArgumentException("weeks must be at least 1");
        }
        return Math.ceilDiv(amount, (long) weeks);
    }

    /**
     * {@code ceil(remaining × annualRateBp × weeks / (52 × 10,000))}: the extra charges of extending a loan by
     * {@code weeks} (round 10 brief, B2; ours: the rate keeps running on the extra weeks).
     */
    public static long extensionCharges(long remaining, int annualRateBp, int weeks) {
        if (remaining < 0 || annualRateBp < 0 || weeks < 0) {
            throw new IllegalArgumentException("remaining, rate and weeks must not be negative");
        }
        return Math.ceilDiv(Math.multiplyExact(Math.multiplyExact(remaining, (long) annualRateBp), (long) weeks),
                WEEKS_PER_YEAR * BP);
    }

    /** {@code floor(amount × 5 / 100)}: the penalty of a missed installment of {@code amount}. */
    public static long missedPenalty(long amount) {
        return Math.multiplyExact(amount, (long) MISSED_PENALTY_PERCENT) / 100;
    }
}
