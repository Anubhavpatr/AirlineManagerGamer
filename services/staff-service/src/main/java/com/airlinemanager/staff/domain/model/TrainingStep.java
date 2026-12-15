package com.airlinemanager.staff.domain.model;

import com.airlinemanager.staff.domain.exception.InvalidTrainingStepException;

/**
 * A training step (round 12 brief T-c; source: entry then professional, then manager): {@code ENTRY} turns recruits
 * into entry workers of the area, {@code PROFESSIONAL} entry workers of the area into professionals of the same area,
 * {@code MANAGER} professionals of the area into managers (no area).
 */
public enum TrainingStep {
    ENTRY,
    PROFESSIONAL,
    MANAGER;

    /** @throws InvalidTrainingStepException {@code staff.invalid_training_step}: missing or unknown */
    public static TrainingStep parse(String value) {
        if (value != null) {
            for (TrainingStep s : values()) {
                if (s.name().equals(value)) {
                    return s;
                }
            }
        }
        throw new InvalidTrainingStepException("step must be one of ENTRY, PROFESSIONAL, MANAGER, not " + value);
    }
}
