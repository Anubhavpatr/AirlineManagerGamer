package com.airlinemanager.network.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * The route discount at a hub: {@code max(minPercent, round(startPercent × decay^n))} where {@code n}
 * is the number of routes opened at the hub, rounded half up (ADR 0015; defaults 70, 0.85, 0).
 * Computed in decimal so that e.g. {@code 70 × 0.85 = 59.5} rounds to 60 on every machine.
 */
public record DiscountCurve(int startPercent, BigDecimal decay, int minPercent) {

    public static final String INVALID = "network.invalid_discount_curve";

    public DiscountCurve {
        Preconditions.require(startPercent >= 0 && startPercent <= 99, INVALID,
                "Start discount must be 0..99 (a free route would be a zero debit)");
        Preconditions.require(minPercent >= 0 && minPercent <= startPercent, INVALID,
                "Minimum discount must be 0..start");
        Preconditions.requireNonNull(decay, INVALID, "Decay is required");
        Preconditions.require(decay.signum() > 0 && decay.compareTo(BigDecimal.ONE) <= 0, INVALID,
                "Decay must be in (0, 1]");
    }

    /** @param routesOpened {@code n}, routes opened at the hub so far */
    public int percentFor(int routesOpened) {
        Preconditions.require(routesOpened >= 0, INVALID, "Routes opened must not be negative");
        BigDecimal factor = decay.pow(routesOpened, MathContext.DECIMAL64);
        int percent = BigDecimal.valueOf(startPercent).multiply(factor)
                .setScale(0, RoundingMode.HALF_UP).intValueExact();
        return Math.max(minPercent, percent);
    }
}
