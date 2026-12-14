package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.util.EnumMap;
import java.util.Map;

/**
 * One row of the services catalogue (round 11 brief S-a; numbers ours). Per step {@code s} of the setting:
 * {@code points[main] += s × mainPerStep}, {@code points[counter] −= s × counterPerStep}, and the cost per
 * passenger changes by {@code s × costPerStep} CASH.
 */
public record PassengerService(ServiceId serviceId, ServiceGroup group, String label, Characteristic main,
                               int mainPerStep, Characteristic counter, int counterPerStep, int costPerStep) {

    public static final String INVALID = "operations.invalid_service";

    public PassengerService {
        Preconditions.requireNonNull(serviceId, INVALID, "serviceId is required");
        Preconditions.requireNonNull(group, INVALID, "group is required");
        Preconditions.requireNonBlank(label, INVALID, "label is required");
        Preconditions.requireNonNull(main, INVALID, "main is required");
        Preconditions.requireNonNull(counter, INVALID, "counter is required");
        Preconditions.require(main != counter, INVALID, "main and counter differ");
        Preconditions.require(mainPerStep > 0 && counterPerStep > 0 && costPerStep > 0, INVALID,
                "per-step numbers are positive");
    }

    /** The signed characteristic points of {@code setting} (main and counterweight; the others 0). */
    public Map<Characteristic, Integer> points(int setting) {
        Map<Characteristic, Integer> points = new EnumMap<>(Characteristic.class);
        points.put(main, setting * mainPerStep);
        points.put(counter, -setting * counterPerStep);
        return points;
    }

    /** The cost per passenger of {@code setting}, CASH (negative = saving). */
    public long costPerPassenger(int setting) {
        return (long) setting * costPerStep;
    }
}
