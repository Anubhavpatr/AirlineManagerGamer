package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;

import java.util.UUID;

/** An aircraft of the Fleet context, seen through the flown-aircraft replica. */
public record AircraftId(UUID value) {

    public static final String INVALID = "operations.invalid_aircraft_id";

    public AircraftId {
        Preconditions.requireNonNull(value, INVALID, "Aircraft id is required");
    }

    public static AircraftId of(String value) {
        try {
            return new AircraftId(UUID.fromString(value));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new InvariantViolationException(INVALID, "Aircraft id must be a UUID");
        }
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
