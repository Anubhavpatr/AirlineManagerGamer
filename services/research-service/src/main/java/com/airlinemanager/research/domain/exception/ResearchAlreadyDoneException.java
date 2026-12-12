package com.airlinemanager.research.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** The research is already done (409). */
public class ResearchAlreadyDoneException extends DomainException {

    public static final String CODE = "research.already_done";

    public ResearchAlreadyDoneException(Object subject) {
        super(CODE, "Already done: " + subject);
    }
}
