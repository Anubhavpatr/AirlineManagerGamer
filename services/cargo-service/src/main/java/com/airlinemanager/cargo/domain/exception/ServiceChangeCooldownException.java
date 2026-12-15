package com.airlinemanager.cargo.domain.exception;

import com.airlinemanager.cargo.domain.model.CargoServiceId;
import com.airlinemanager.domaincore.DomainException;

import java.time.Instant;

/** The service changed less than one game day ago (409, with {@code changeableAt}). */
public class ServiceChangeCooldownException extends DomainException {

    public static final String CODE = "cargo.service_change_cooldown";

    private final Instant changeableAt;

    public ServiceChangeCooldownException(CargoServiceId serviceId, Instant changeableAt) {
        super(CODE, serviceId + " can change again at game time " + changeableAt);
        this.changeableAt = changeableAt;
    }

    /** Game instant from which the service can change again. */
    public Instant changeableAt() {
        return changeableAt;
    }
}
