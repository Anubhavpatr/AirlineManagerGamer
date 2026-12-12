package com.airlinemanager.research.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** Another research is waiting for its payment or running (409): one at a time. */
public class ResearchBusyException extends DomainException {

    public static final String CODE = "research.busy";

    public ResearchBusyException(Object subject) {
        super(CODE, "A research is already active: " + subject);
    }
}
