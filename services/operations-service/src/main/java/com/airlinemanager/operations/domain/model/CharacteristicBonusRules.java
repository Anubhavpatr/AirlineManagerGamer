package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.math.BigDecimal;

/**
 * Bonus sizes of the characteristics (round 9 brief, B4; all ours, {@code app.operations.characteristics.*}).
 * Demand bonuses are basis points at a value of 1000 (the same malus at 0, none at 500).
 *
 * @param valueForMoneyBp economy demand on routes shorter than {@code shortHaulLimitKm} (800 = 8 %)
 * @param comfortBp       business and first demand (1000 = 10 %)
 * @param reliabilityBp   economy and business demand (500 = 5 %)
 * @param onboardBp       every class on routes of at least {@code shortHaulLimitKm} (800 = 8 %)
 * @param extrasMax       extra revenue per carried passenger and leg at 1000 (4 CASH); nothing at or below 500
 */
public record CharacteristicBonusRules(int valueForMoneyBp, int comfortBp, int reliabilityBp, int onboardBp,
                                       BigDecimal extrasMax, long shortHaulLimitKm) {

    public static final String INVALID = "operations.invalid_characteristic_rules";

    public CharacteristicBonusRules {
        Preconditions.require(valueForMoneyBp >= 0 && comfortBp >= 0 && reliabilityBp >= 0 && onboardBp >= 0,
                INVALID, "bonus sizes must not be negative");
        Preconditions.require(valueForMoneyBp + reliabilityBp + onboardBp < 10_000
                && comfortBp + reliabilityBp + onboardBp < 10_000, INVALID, "a malus can never remove all demand");
        Preconditions.require(extrasMax != null && extrasMax.signum() >= 0, INVALID, "extrasMax must not be negative");
        Preconditions.require(shortHaulLimitKm > 0, INVALID, "shortHaulLimitKm must be positive");
    }

    /** The brief's numbers: 8 %, 10 %, 5 %, 8 %, 4 CASH, 3,000 km. */
    public static CharacteristicBonusRules defaults() {
        return new CharacteristicBonusRules(800, 1000, 500, 800, new BigDecimal("4"), 3000);
    }
}
