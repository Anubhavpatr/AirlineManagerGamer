package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * A research discount on a study fee, in whole percent (round 8, ADR 0028):
 * {@code fee = floor(baseFee × (100 − percent) / 100)}.
 */
public record StudyDiscount(int percent) {

    public static final StudyDiscount NONE = new StudyDiscount(0);
    /** The fee never drops to nothing (the wallet refuses amounts ≤ 0): research totals stop at 60 % anyway. */
    public static final int MAX_PERCENT = 90;

    public StudyDiscount {
        Preconditions.require(percent >= 0 && percent <= MAX_PERCENT, MarketStudy.INVALID,
                "A study discount is 0 to " + MAX_PERCENT + " %");
    }

    /** A total from a research event, brought into range ({@code < 0} → 0, {@code > MAX_PERCENT} → MAX_PERCENT). */
    public static StudyDiscount clamped(long percent) {
        return new StudyDiscount((int) Math.max(0, Math.min(MAX_PERCENT, percent)));
    }

    public long apply(long baseFee) {
        Preconditions.require(baseFee > 0, MarketStudy.INVALID, "A base fee is positive");
        return Math.floorDiv(baseFee * (100 - percent), 100);
    }
}
