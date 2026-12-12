package com.airlinemanager.research.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** The player already converted R$ this game day (409). */
public class LabLimitException extends DomainException {

    public static final String CODE = "research.lab_limit";

    public LabLimitException(Object subject) {
        super(CODE, "Already converted on game day " + subject);
    }
}
