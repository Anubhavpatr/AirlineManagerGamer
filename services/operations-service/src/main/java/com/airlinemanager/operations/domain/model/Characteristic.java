package com.airlinemanager.operations.domain.model;

import java.util.List;

/**
 * The passenger characteristics of an airline (round 9 brief, B4), each 0..1000, derived per game day.
 * The first five can receive research points (progression's {@code CharacteristicPointsAllocated});
 * {@code SAFETY} is fixed at 500 in round 9.
 */
public enum Characteristic {
    VALUE_FOR_MONEY,
    COMFORT,
    RELIABILITY,
    ONBOARD_EXPERIENCE,
    EXTRAS,
    SAFETY;

    /** The characteristics research points can be allocated to (not {@code SAFETY}). */
    public static final List<Characteristic> ALLOCATABLE = List.of(VALUE_FOR_MONEY, COMFORT, RELIABILITY,
            ONBOARD_EXPERIENCE, EXTRAS);

    /** The characteristic with this name, or {@code null} for an unknown one (a consumer ignores it). */
    public static Characteristic parseOrNull(String name) {
        if (name == null) {
            return null;
        }
        for (Characteristic c : values()) {
            if (c.name().equals(name)) {
                return c;
            }
        }
        return null;
    }
}
