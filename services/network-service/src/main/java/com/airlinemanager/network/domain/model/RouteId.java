package com.airlinemanager.network.domain.model;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;

import java.util.UUID;

/** Identity of a {@link Route}. */
public record RouteId(UUID value) {

    public static final String INVALID = "network.invalid_route_id";

    public RouteId {
        Preconditions.requireNonNull(value, INVALID, "Route id is required");
    }

    public static RouteId newId() {
        return new RouteId(UUID.randomUUID());
    }

    public static RouteId of(String value) {
        try {
            return new RouteId(UUID.fromString(value));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new InvariantViolationException(INVALID, "Route id must be a UUID");
        }
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
