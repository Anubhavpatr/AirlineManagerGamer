package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;

import java.util.UUID;

/** The hub a route starts at (Network context); null for routes from before hubs. */
public record HubId(UUID value) {

    public static final String INVALID = "operations.invalid_hub_id";

    public HubId {
        Preconditions.requireNonNull(value, INVALID, "Hub id is required");
    }

    public static HubId of(String value) {
        try {
            return new HubId(UUID.fromString(value));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new InvariantViolationException(INVALID, "Hub id must be a UUID");
        }
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
