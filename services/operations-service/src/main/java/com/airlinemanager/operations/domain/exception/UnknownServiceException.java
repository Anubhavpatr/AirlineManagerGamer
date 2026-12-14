package com.airlinemanager.operations.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** No service of the catalogue has this id (404). */
public class UnknownServiceException extends DomainException {

    public static final String CODE = "operations.unknown_service";

    public UnknownServiceException(String serviceId) {
        super(CODE, "No service " + serviceId);
    }
}
