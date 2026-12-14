package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * What the characteristics and the spending level of one game day change in the route calculation
 * (round 9 brief, B3 and B4): demand bonuses in basis points by class and route length, extra revenue per
 * carried passenger and leg, and the cost multiplier of the spending level. {@link #NEUTRAL} changes nothing.
 * Round 11 (brief S-b, ADR 0038): {@code servicesCostPerPassenger}, CASH per carried passenger (both legs counted),
 * the sum of the service settings' costs; may be negative (a saving).
 */
public record DayEffects(int economyShortHaulBp, int premiumBp, int economyBusinessBp, int longHaulBp,
                         BigDecimal extrasPerPassenger, SpendingLevel spending, long shortHaulLimitKm,
                         long servicesCostPerPassenger) {

    public static final DayEffects NEUTRAL = new DayEffects(0, 0, 0, 0, BigDecimal.ZERO.setScale(2), SpendingLevel.NEUTRAL,
            CharacteristicBonusRules.defaults().shortHaulLimitKm());

    public DayEffects {
        Preconditions.require(extrasPerPassenger != null && extrasPerPassenger.signum() >= 0,
                CharacteristicValues.INVALID, "extras must not be negative");
        Preconditions.requireNonNull(spending, CharacteristicValues.INVALID, "spending is required");
        Preconditions.require(shortHaulLimitKm > 0, CharacteristicValues.INVALID, "shortHaulLimitKm must be positive");
    }

    /** The round 9 effects, without services cost. */
    public DayEffects(int economyShortHaulBp, int premiumBp, int economyBusinessBp, int longHaulBp,
                      BigDecimal extrasPerPassenger, SpendingLevel spending, long shortHaulLimitKm) {
        this(economyShortHaulBp, premiumBp, economyBusinessBp, longHaulBp, extrasPerPassenger, spending,
                shortHaulLimitKm, 0);
    }

    /** Neutral bonuses with only the spending level's cost multiplier. */
    public static DayEffects spendingOnly(SpendingLevel spending) {
        return new DayEffects(0, 0, 0, 0, BigDecimal.ZERO.setScale(2), spending, NEUTRAL.shortHaulLimitKm());
    }

    /** The summed demand bonus of {@code seatClass} on a route of {@code distanceKm}, basis points. */
    public int demandBp(SeatClass seatClass, long distanceKm) {
        boolean shortHaul = distanceKm < shortHaulLimitKm;
        int longHaul = shortHaul ? 0 : longHaulBp;
        return switch (seatClass) {
            case ECONOMY -> (shortHaul ? economyShortHaulBp : 0) + economyBusinessBp + longHaul;
            case BUSINESS -> premiumBp + economyBusinessBp + longHaul;
            case FIRST -> premiumBp + longHaul;
        };
    }

    /** Weekly base demand with the bonus: {@code floor(base × (10,000 + bp) / 10,000)}, never negative. */
    public long boostedWeeklyDemand(long base, SeatClass seatClass, long distanceKm) {
        long factor = Math.max(0, 10_000L + demandBp(seatClass, distanceKm));
        return Math.multiplyExact(base, factor) / 10_000L;
    }

    /** {@code (10,000 + level) / 10,000}. */
    public BigDecimal costMultiplier() {
        return spending.costMultiplier();
    }

    /** Basis points as a percentage with 2 decimals. */
    public static BigDecimal percent(int bp) {
        return BigDecimal.valueOf(bp).divide(BigDecimal.valueOf(100), 2, RoundingMode.UNNECESSARY);
    }
}
