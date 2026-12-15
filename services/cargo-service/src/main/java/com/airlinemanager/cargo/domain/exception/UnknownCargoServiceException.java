package com.airlinemanager.cargo.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** No such cargo service (404). */
public class UnknownCargoServiceException extends DomainException {

    public static final String CODE = "cargo.unknown_service";

    public UnknownCargoServiceException(String serviceId) {
        super(CODE, "No cargo service " + serviceId);
    }
}
