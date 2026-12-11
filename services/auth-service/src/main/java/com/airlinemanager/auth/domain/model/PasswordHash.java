package com.airlinemanager.auth.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/** Output of the {@code PasswordHasher} port. Never leaves the Identity context. */
public record PasswordHash(String value) {

    public PasswordHash {
        Preconditions.requireNonBlank(value, "identity.invalid_password_hash", "Password hash is required");
    }

    @Override
    public String toString() {
        return "PasswordHash[***]";
    }
}
