package com.airlinemanager.auth.domain.exception;

import com.airlinemanager.domaincore.DomainException;

public class EmailAlreadyRegisteredException extends DomainException {

    public static final String CODE = "identity.email_already_registered";

    public EmailAlreadyRegisteredException() {
        super(CODE, "Email already registered");
    }
}
