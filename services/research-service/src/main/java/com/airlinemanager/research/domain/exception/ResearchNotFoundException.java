package com.airlinemanager.research.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** No research with that id (404). */
public class ResearchNotFoundException extends DomainException {

    public static final String CODE = "research.not_found";

    public ResearchNotFoundException(Object subject) {
        super(CODE, "No research " + subject);
    }
}
