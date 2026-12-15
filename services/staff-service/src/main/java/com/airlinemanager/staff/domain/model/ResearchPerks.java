package com.airlinemanager.staff.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * What a player's research gives their staff (round 13 brief U-b and U-e, ADR 0045): a discount on hiring, a discount
 * on training (percent) and a bonus on the workers a manager covers. Each value is the player's total, so merging
 * keeps the larger one of each kind: idempotent, and independent of the order of the events.
 */
public record ResearchPerks(int hiringDiscountPercent, int trainingDiscountPercent, int managerCoverBonus) {

    public static final String INVALID = "staff.invalid_research_perks";
    /** A cost never becomes 0: the wallet only takes positive amounts. */
    public static final int MAX_DISCOUNT_PERCENT = 99;
    public static final int MAX_COVER_BONUS = 1_000;
    public static final ResearchPerks NONE = new ResearchPerks(0, 0, 0);

    public ResearchPerks {
        Preconditions.require(hiringDiscountPercent >= 0 && hiringDiscountPercent <= MAX_DISCOUNT_PERCENT
                && trainingDiscountPercent >= 0 && trainingDiscountPercent <= MAX_DISCOUNT_PERCENT, INVALID,
                "discounts must be 0 to " + MAX_DISCOUNT_PERCENT + " percent");
        Preconditions.require(managerCoverBonus >= 0 && managerCoverBonus <= MAX_COVER_BONUS, INVALID,
                "the cover bonus must be 0 to " + MAX_COVER_BONUS);
    }

    /** The perks of one event, each value moved into its range. */
    public static ResearchPerks clamped(long hiringDiscount, long trainingDiscount, long coverBonus) {
        return new ResearchPerks(clamp(hiringDiscount, MAX_DISCOUNT_PERCENT),
                clamp(trainingDiscount, MAX_DISCOUNT_PERCENT), clamp(coverBonus, MAX_COVER_BONUS));
    }

    private static int clamp(long value, int max) {
        return (int) Math.max(0, Math.min(max, value));
    }

    /** The larger total of each kind. */
    public ResearchPerks merge(ResearchPerks other) {
        Preconditions.requireNonNull(other, INVALID, "perks are required");
        return new ResearchPerks(Math.max(hiringDiscountPercent, other.hiringDiscountPercent),
                Math.max(trainingDiscountPercent, other.trainingDiscountPercent),
                Math.max(managerCoverBonus, other.managerCoverBonus));
    }

    public boolean isNone() {
        return equals(NONE);
    }

    /** The configured wages with the discounted hiring cost and the raised manager cover. */
    public Wages applyTo(Wages base) {
        Preconditions.requireNonNull(base, INVALID, "wages are required");
        return new Wages(base.agencyPerDay(), base.permanentPerDay(), discounted(base.hiringCost(),
                hiringDiscountPercent), base.entryPerDay(), base.professionalPerDay(), base.managerPerDay(),
                Math.addExact(base.coverPerManager(), managerCoverBonus));
    }

    /** The configured training costs, each step discounted. */
    public TrainingCosts applyTo(TrainingCosts base) {
        Preconditions.requireNonNull(base, INVALID, "training costs are required");
        return new TrainingCosts(discounted(base.entry(), trainingDiscountPercent),
                discounted(base.professional(), trainingDiscountPercent),
                discounted(base.manager(), trainingDiscountPercent));
    }

    /** {@code cost − floor(cost × percent / 100)}. */
    static long discounted(long cost, int percent) {
        return cost - Math.multiplyExact(cost, percent) / 100;
    }
}
