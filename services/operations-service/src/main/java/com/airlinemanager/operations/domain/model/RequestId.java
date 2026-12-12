package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;

import java.util.UUID;

/** The id of a request to the wallet (ADR 0006); the wallet echoes it in its answer. */
public record RequestId(UUID value) {

    public static final String INVALID = "operations.invalid_request_id";

    public RequestId {
        Preconditions.requireNonNull(value, INVALID, "Request id is required");
    }

    public static RequestId newId() {
        return new RequestId(UUID.randomUUID());
    }

    public static RequestId of(String value) {
        try {
            return new RequestId(UUID.fromString(value));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new InvariantViolationException(INVALID, "Request id must be a UUID");
        }
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
