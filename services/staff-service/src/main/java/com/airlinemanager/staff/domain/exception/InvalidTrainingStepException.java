package com.airlinemanager.staff.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** An unknown or missing training step (400). */
public class InvalidTrainingStepException extends DomainException {

    public static final String CODE = "staff.invalid_training_step";

    public InvalidTrainingStepException(String message) {
        super(CODE, message);
    }
}
