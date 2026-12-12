package com.airlinemanager.network.domain.model;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;

import java.util.UUID;

/** Identity of a {@link Hub}. */
public record HubId(UUID value) {

    public static final String INVALID = "network.invalid_hub_id";

    public HubId {
        Preconditions.requireNonNull(value, INVALID, "Hub id is required");
    }

    public static HubId newId() {
        return new HubId(UUID.randomUUID());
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
