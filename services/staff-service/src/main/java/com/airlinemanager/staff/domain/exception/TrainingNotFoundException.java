package com.airlinemanager.staff.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** No training request with this id for this player (404). */
public class TrainingNotFoundException extends DomainException {

    public static final String CODE = "staff.training_not_found";

    public TrainingNotFoundException(String message) {
        super(CODE, message);
    }
}
