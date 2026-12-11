package com.airlinemanager.auth.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** Deliberately does not say whether the username exists. */
public class InvalidCredentialsException extends DomainException {

    public static final String CODE = "identity.invalid_credentials";

    public InvalidCredentialsException() {
        super(CODE, "Invalid username or password");
    }
}
