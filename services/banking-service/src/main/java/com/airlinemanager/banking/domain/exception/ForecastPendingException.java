package com.airlinemanager.banking.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** Round 12 (brief M-b): the player has a market loan whose forecast is not judged yet: one at a time (409). */
public class ForecastPendingException extends DomainException {

    public static final String CODE = "banking.forecast_pending";

    public ForecastPendingException(String message) {
        super(CODE, message);
    }
}
