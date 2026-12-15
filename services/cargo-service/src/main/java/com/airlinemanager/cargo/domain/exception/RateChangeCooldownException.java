package com.airlinemanager.cargo.domain.exception;

import com.airlinemanager.cargo.domain.model.RouteId;
import com.airlinemanager.domaincore.DomainException;

import java.time.Instant;

/** The rate changed less than one game day ago (409, with {@code changeableAt}). */
public class RateChangeCooldownException extends DomainException {

    public static final String CODE = "cargo.rate_change_cooldown";

    private final Instant changeableAt;

    public RateChangeCooldownException(RouteId routeId, Instant changeableAt) {
        super(CODE, "The rate of route " + routeId + " can change again at game time " + changeableAt);
        this.changeableAt = changeableAt;
    }

    /** Game instant from which the rate can change again. */
    public Instant changeableAt() {
        return changeableAt;
    }
}
