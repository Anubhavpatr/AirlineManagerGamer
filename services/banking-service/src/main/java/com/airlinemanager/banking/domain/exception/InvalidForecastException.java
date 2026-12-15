package com.airlinemanager.banking.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** Round 12 (brief M-d): the forecast is missing or beyond the allowed magnitude (400). */
public class InvalidForecastException extends DomainException {

    public static final String CODE = "banking.invalid_forecast";

    public InvalidForecastException(String message) {
        super(CODE, message);
    }
}
