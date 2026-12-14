package com.airlinemanager.operations.domain.model;

import com.airlinemanager.operations.domain.exception.SpendingOutOfRangeException;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * The player's expenses scale (round 9 brief, B3; source: −500..+500 centred on zero lowers or raises
 * per-flight costs). Every cost of a day is multiplied by {@code (10,000 + level) / 10,000}.
 */
public record SpendingLevel(int value) {

    public static final int MIN = -500;
    public static final int MAX = 500;
    public static final SpendingLevel NEUTRAL = new SpendingLevel(0);

    public SpendingLevel {
        if (value < MIN || value > MAX) {
            throw new SpendingOutOfRangeException(value);
        }
    }

    /** {@code (10,000 + level) / 10,000}, exact (4 decimals). */
    public BigDecimal costMultiplier() {
        return BigDecimal.valueOf(10_000L + value).divide(BigDecimal.valueOf(10_000), 4, RoundingMode.UNNECESSARY);
    }

    /** The cost change in percent, 2 decimals (−5.00 .. +5.00). */
    public BigDecimal costPercent() {
        return BigDecimal.valueOf(value).divide(BigDecimal.valueOf(100), 2, RoundingMode.UNNECESSARY);
    }
}
