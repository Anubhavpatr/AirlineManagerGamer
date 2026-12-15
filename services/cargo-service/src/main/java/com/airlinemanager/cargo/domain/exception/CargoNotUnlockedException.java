package com.airlinemanager.cargo.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** Research has not opened cargo for the player yet (409). */
public class CargoNotUnlockedException extends DomainException {

    public static final String CODE = "cargo.not_unlocked";

    public CargoNotUnlockedException() {
        super(CODE, "Research has not opened cargo yet");
    }
}
