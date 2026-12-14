package com.airlinemanager.staff.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** A training of this player still waits for the wallet (409). */
public class TrainingPendingException extends DomainException {

    public static final String CODE = "staff.training_pending";

    public TrainingPendingException(String message) {
        super(CODE, message);
    }
}
