package com.airlinemanager.fleet.domain.exception;

import com.airlinemanager.domaincore.DomainException;

/** No aircraft order with this id for this player (another player's order is "not found" too). */
public class OrderNotFoundException extends DomainException {

    public static final String CODE = "fleet.order_not_found";

    public OrderNotFoundException(String message) {
        super(CODE, message);
    }
}
