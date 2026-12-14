package com.airlinemanager.staff.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** More workers than agency workers to hire (409). */
public class NotEnoughAgencyWorkersException extends DomainException {

    public static final String CODE = "staff.not_enough_agency_workers";

    public NotEnoughAgencyWorkersException(String message) {
        super(CODE, message);
    }
}
