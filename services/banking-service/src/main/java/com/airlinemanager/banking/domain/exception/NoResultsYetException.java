package com.airlinemanager.banking.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** Round 12 (brief M-b): no structural profit of the player in the last 7 game days, nothing to forecast from (409). */
public class NoResultsYetException extends DomainException {

    public static final String CODE = "banking.no_results_yet";

    public NoResultsYetException(String message) {
        super(CODE, message);
    }
}
