package com.airlinemanager.research.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** The research's prerequisites are not all done yet (409). */
public class ResearchLockedException extends DomainException {

    public static final String CODE = "research.locked";

    public ResearchLockedException(Object subject) {
        super(CODE, "Prerequisites missing for " + subject);
    }
}
