package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/** The six characteristic values of one game day, each 0..1000 (round 9 brief, B4). */
public record CharacteristicValues(Map<Characteristic, Integer> values) {

    public static final String INVALID = "operations.invalid_characteristics";

    public CharacteristicValues {
        Preconditions.requireNonNull(values, INVALID, "values are required");
        EnumMap<Characteristic, Integer> copy = new EnumMap<>(Characteristic.class);
        for (Characteristic c : Characteristic.values()) {
            Integer v = values.get(c);
            Preconditions.require(v != null && v >= 0 && v <= 1000, INVALID, c + " must be 0..1000");
            copy.put(c, v);
        }
        values = Collections.unmodifiableMap(copy);
    }

    public int of(Characteristic c) {
        return values.get(c);
    }
}
