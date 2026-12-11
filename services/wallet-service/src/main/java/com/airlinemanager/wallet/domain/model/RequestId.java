package com.airlinemanager.wallet.domain.model;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;

import java.util.UUID;

/**
 * Chosen by whoever asks for a credit or debit, and echoed in the answer so the asker can
 * correlate it. A wallet handles each request id once: asking again gets the same answer.
 */
public record RequestId(UUID value) {

    public static final String INVALID = "wallet.invalid_request_id";

    public RequestId {
        Preconditions.requireNonNull(value, INVALID, "Request id is required");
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
