package com.airlinemanager.fleet.domain.model;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;

import java.util.UUID;

/** Identity of an {@link AircraftOrder}. */
public record AircraftOrderId(UUID value) {

    public static final String INVALID = "fleet.invalid_order_id";

    public AircraftOrderId {
        Preconditions.requireNonNull(value, INVALID, "Order id is required");
    }

    public static AircraftOrderId newId() {
        return new AircraftOrderId(UUID.randomUUID());
    }

    public static AircraftOrderId of(String value) {
        try {
            return new AircraftOrderId(UUID.fromString(value));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new InvariantViolationException(INVALID, "Order id must be a UUID");
        }
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
