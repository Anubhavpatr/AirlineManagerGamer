package com.airlinemanager.fleet.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/**
 * The sale value, computed again under the aircraft's row lock, is below the {@code minValue} the
 * player accepted (the quote is stale: wear or age moved on). The player asks for a new quote.
 */
public class SaleValueChangedException extends DomainException {

    public static final String CODE = "fleet.sale_value_changed";

    public SaleValueChangedException(String message) {
        super(CODE, message);
    }
}
