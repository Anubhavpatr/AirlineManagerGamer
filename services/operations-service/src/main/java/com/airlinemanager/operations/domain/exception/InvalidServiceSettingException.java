package com.airlinemanager.operations.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** A service setting must be an integer in −2..2 (400). */
public class InvalidServiceSettingException extends DomainException {

    public static final String CODE = "operations.invalid_setting";

    public InvalidServiceSettingException(String setting) {
        super(CODE, "A service setting is an integer from -2 to 2, not " + setting);
    }
}
