package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;

import java.util.UUID;

/** A paid {@link MarketStudy}. */
public record StudyId(UUID value) {

    public static final String INVALID = "operations.invalid_study_id";

    public StudyId {
        Preconditions.requireNonNull(value, INVALID, "Study id is required");
    }

    public static StudyId newId() {
        return new StudyId(UUID.randomUUID());
    }

    public static StudyId of(String value) {
        try {
            return new StudyId(UUID.fromString(value));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new InvariantViolationException(INVALID, "Study id must be a UUID");
        }
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
