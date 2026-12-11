package com.airlinemanager.auth.domain.exception;

import com.airlinemanager.domaincore.DomainException;

public class UsernameAlreadyTakenException extends DomainException {

    public static final String CODE = "identity.username_taken";

    public UsernameAlreadyTakenException() {
        super(CODE, "Username already taken");
    }
}
