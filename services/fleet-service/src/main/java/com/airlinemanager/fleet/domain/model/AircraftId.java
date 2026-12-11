package com.airlinemanager.fleet.domain.model;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;

import java.util.UUID;

/** Identity of an {@link Aircraft}. */
public record AircraftId(UUID value) {

    public static final String INVALID = "fleet.invalid_aircraft_id";

    public AircraftId {
        Preconditions.requireNonNull(value, INVALID, "Aircraft id is required");
    }

    public static AircraftId newId() {
        return new AircraftId(UUID.randomUUID());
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
