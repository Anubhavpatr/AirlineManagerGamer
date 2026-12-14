package com.airlinemanager.progression.domain.model;

import com.airlinemanager.progression.domain.exception.InvalidCharacteristicException;

import java.util.Locale;

/**
 * The five passenger characteristics points can be allocated to (round 9 brief, A). {@code SAFETY} is a
 * characteristic of Operations but takes no points.
 */
public enum Characteristic {
    VALUE_FOR_MONEY, COMFORT, RELIABILITY, ONBOARD_EXPERIENCE, EXTRAS;

    /** @throws InvalidCharacteristicException for {@code SAFETY}, an unknown name or {@code null} */
    public static Characteristic parse(String value) {
        if (value != null) {
            String name = value.trim().toUpperCase(Locale.ROOT);
            for (Characteristic c : values()) {
                if (c.name().equals(name)) {
                    return c;
                }
            }
        }
        throw new InvalidCharacteristicException("Points go to VALUE_FOR_MONEY, COMFORT, RELIABILITY,"
                + " ONBOARD_EXPERIENCE or EXTRAS, not " + value);
    }
}
