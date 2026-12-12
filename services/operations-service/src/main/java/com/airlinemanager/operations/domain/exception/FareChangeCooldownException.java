package com.airlinemanager.operations.domain.exception;

import com.airlinemanager.domaincore.DomainException;

import java.time.Instant;

/** The fares of the route changed less than the cooldown ago (409). */
public class FareChangeCooldownException extends DomainException {

    public static final String CODE = "operations.fare_change_cooldown";

    private final Instant changeableAt;

    public FareChangeCooldownException(Object routeId, Instant changeableAt) {
        super(CODE, "The fares of route " + routeId + " can change again at game time " + changeableAt);
        this.changeableAt = changeableAt;
    }

    /** Game instant from which the fares can change again. */
    public Instant changeableAt() {
        return changeableAt;
    }
}
