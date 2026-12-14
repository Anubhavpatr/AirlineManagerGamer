package com.airlinemanager.operations.domain.exception;

import com.airlinemanager.domaincore.DomainException;
import com.airlinemanager.operations.domain.model.ServiceId;

import java.time.Instant;

/** The service changed less than one game day ago (409, with {@code changeableAt}). */
public class ServiceChangeCooldownException extends DomainException {

    public static final String CODE = "operations.service_change_cooldown";

    private final Instant changeableAt;

    public ServiceChangeCooldownException(ServiceId serviceId, Instant changeableAt) {
        super(CODE, serviceId + " can change again at game time " + changeableAt);
        this.changeableAt = changeableAt;
    }

    /** Game instant from which the service can change again. */
    public Instant changeableAt() {
        return changeableAt;
    }
}
