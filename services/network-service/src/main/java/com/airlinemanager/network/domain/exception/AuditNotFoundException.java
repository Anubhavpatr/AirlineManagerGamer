package com.airlinemanager.network.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** No audit with this id belongs to the player (another player's audit is "not found" too). */
public class AuditNotFoundException extends DomainException {

    public static final String CODE = "network.audit_not_found";

    public AuditNotFoundException(String id) {
        super(CODE, "No audit " + id);
    }
}
