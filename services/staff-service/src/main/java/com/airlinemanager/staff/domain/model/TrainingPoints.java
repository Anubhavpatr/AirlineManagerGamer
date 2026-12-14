package com.airlinemanager.staff.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/** {@code T[c]}: the training points of the six characteristics (round 12 brief T-d), all present, each 0..150. */
public record TrainingPoints(Map<Characteristic, Integer> values) {

    public static final String INVALID = "staff.invalid_training_points";

    public TrainingPoints {
        Preconditions.requireNonNull(values, INVALID, "values are required");
        EnumMap<Characteristic, Integer> copy = new EnumMap<>(Characteristic.class);
        for (Characteristic c : Characteristic.values()) {
            Integer v = values.get(c);
            Preconditions.require(v != null && v >= 0 && v <= TrainingGauges.CAP, INVALID,
                    c + " points must be 0.." + TrainingGauges.CAP);
            copy.put(c, v);
        }
        values = Collections.unmodifiableMap(copy);
    }

    public static TrainingPoints none() {
        EnumMap<Characteristic, Integer> zero = new EnumMap<>(Characteristic.class);
        for (Characteristic c : Characteristic.values()) {
            zero.put(c, 0);
        }
        return new TrainingPoints(zero);
    }

    public int of(Characteristic c) {
        return values.get(c);
    }
}
