package com.airlinemanager.fleet.domain.model;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;

import java.util.UUID;

/** The id fleet-service gives a money request to the wallet (purchase, check, refund). The wallet echoes it in its answer (ADR 0006). */
public record RequestId(UUID value) {

    public static final String INVALID = "fleet.invalid_request_id";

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
