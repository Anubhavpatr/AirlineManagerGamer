package com.airlinemanager.operations.domain.exception;

import com.airlinemanager.domaincore.DomainException;

import java.time.Instant;

/** The spending level changed less than one game day ago (409, with {@code changeableAt}). */
public class SpendingChangeCooldownException extends DomainException {

    public static final String CODE = "operations.spending_change_cooldown";

    private final Instant changeableAt;

    public SpendingChangeCooldownException(Instant changeableAt) {
        super(CODE, "The spending level can change again at game time " + changeableAt);
        this.changeableAt = changeableAt;
    }

    /** Game instant from which the level can change again. */
    public Instant changeableAt() {
        return changeableAt;
    }
}
