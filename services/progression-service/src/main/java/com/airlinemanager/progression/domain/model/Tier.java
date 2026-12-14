package com.airlinemanager.progression.domain.model;

import com.airlinemanager.progression.domain.exception.InvalidTierException;

import java.util.Locale;

/**
 * Star categories of the ranking filter (round 9 brief, A; source: three categories, names ours):
 * {@code NONE} (0 stars), {@code REGIONAL} (1–3), {@code CONTINENTAL} (4–6), {@code GLOBAL} (7–10).
 */
public enum Tier {
    NONE, REGIONAL, CONTINENTAL, GLOBAL;

    public static Tier of(int stars) {
        if (stars <= 0) {
            return NONE;
        }
        if (stars <= 3) {
            return REGIONAL;
        }
        return stars <= 6 ? CONTINENTAL : GLOBAL;
    }

    /** A tier filter value (case-insensitive). @throws InvalidTierException for anything else */
    public static Tier parse(String value) {
        if (value != null) {
            for (Tier t : values()) {
                if (t.name().equals(value.trim().toUpperCase(Locale.ROOT))) {
                    return t;
                }
            }
        }
        throw new InvalidTierException("The tier is NONE, REGIONAL, CONTINENTAL or GLOBAL, not " + value);
    }
}
