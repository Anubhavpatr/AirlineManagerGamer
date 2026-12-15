package com.airlinemanager.cargo.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** The setting is missing or not a whole number from −2 to 2 (400). */
public class InvalidCargoSettingException extends DomainException {

    public static final String CODE = "cargo.invalid_setting";

    public InvalidCargoSettingException(Integer setting) {
        super(CODE, "A setting is a whole number from -2 to 2, got " + setting);
    }
}
