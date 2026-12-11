package com.airlinemanager.domaincore;

import java.util.Objects;

/**
 * Base class for business-rule violations. {@link #code()} is a stable, machine-readable code
 * (e.g. {@code identity.username_taken}) that adapters expose to clients; never change a
 * published code.
 */
public abstract class DomainException extends RuntimeException {

    private final String code;

    protected DomainException(String code, String message) {
        super(message);
        this.code = Objects.requireNonNull(code, "code");
    }

    public final String code() {
        return code;
    }
}
