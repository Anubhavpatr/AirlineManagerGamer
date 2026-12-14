package com.airlinemanager.staff.domain.model;

import com.airlinemanager.staff.domain.exception.InvalidAreaException;

/**
 * A training area (round 12 brief T-b; four areas, ours): entry workers and professionals belong to one. In this order
 * (the API order and the retirement order). Its label and characteristics: {@link TrainingAreas}.
 */
public enum TrainingArea {
    GROUND,
    CABIN,
    COMMERCIAL,
    TECHNICAL;

    /** @throws InvalidAreaException {@code staff.invalid_area}: missing or not one of the four */
    public static TrainingArea parse(String value) {
        if (value != null) {
            for (TrainingArea a : values()) {
                if (a.name().equals(value)) {
                    return a;
                }
            }
        }
        throw new InvalidAreaException("area must be one of GROUND, CABIN, COMMERCIAL, TECHNICAL, not " + value);
    }
}
