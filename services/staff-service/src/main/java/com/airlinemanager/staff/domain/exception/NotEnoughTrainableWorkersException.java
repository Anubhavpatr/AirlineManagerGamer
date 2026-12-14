package com.airlinemanager.staff.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** More workers than can take this training step in this area (409). */
public class NotEnoughTrainableWorkersException extends DomainException {

    public static final String CODE = "staff.not_enough_trainable_workers";

    public NotEnoughTrainableWorkersException(String message) {
        super(CODE, message);
    }
}
