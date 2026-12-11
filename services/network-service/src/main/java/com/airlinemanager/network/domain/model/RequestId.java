package com.airlinemanager.network.domain.model;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;

import java.util.UUID;

/**
 * The id network-service gives a request to the wallet (a debit to open a route, a refund). The
 * wallet echoes it in its answer, which is how the answer finds its route (ADR 0006).
 */
public record RequestId(UUID value) {

    public static final String INVALID = "network.invalid_request_id";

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
