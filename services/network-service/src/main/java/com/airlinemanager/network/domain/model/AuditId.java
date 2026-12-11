package com.airlinemanager.network.domain.model;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;

import java.util.UUID;

/** Identity of a {@link RouteAudit}. */
public record AuditId(UUID value) {

    public static final String INVALID = "network.invalid_audit_id";

    public AuditId {
        Preconditions.requireNonNull(value, INVALID, "Audit id is required");
    }

    public static AuditId newId() {
        return new AuditId(UUID.randomUUID());
    }

    public static AuditId of(String value) {
        try {
            return new AuditId(UUID.fromString(value));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new InvariantViolationException(INVALID, "Audit id must be a UUID");
        }
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
