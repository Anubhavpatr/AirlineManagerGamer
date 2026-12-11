package com.airlinemanager.fleet.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** No aircraft model with this id in the catalogue. */
public class ModelNotFoundException extends DomainException {

    public static final String CODE = "fleet.model_not_found";

    public ModelNotFoundException(String message) {
        super(CODE, message);
    }
}
