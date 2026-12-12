package com.airlinemanager.research.domain.model;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;

import java.util.UUID;

/** The id of a Lab conversion. */
public record ConversionId(UUID value) {

    public static final String INVALID = "research.invalid_conversion_id";

    public ConversionId {
        Preconditions.requireNonNull(value, INVALID, "Conversion id is required");
    }

    public static ConversionId newId() {
        return new ConversionId(UUID.randomUUID());
    }

    public static ConversionId of(String value) {
        try {
            return new ConversionId(UUID.fromString(value));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new InvariantViolationException(INVALID, "Conversion id must be a UUID");
        }
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
