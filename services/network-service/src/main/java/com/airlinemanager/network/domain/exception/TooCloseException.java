package com.airlinemanager.network.domain.exception;

import com.airlinemanager.domaincore.DomainException;
import com.airlinemanager.network.domain.model.Iata;

/** The two airports are closer than the minimum route distance. */
public class TooCloseException extends DomainException {

    public static final String CODE = "network.too_close";

    public TooCloseException(Iata from, Iata to, long distanceKm, long minimumKm) {
        super(CODE, from + " and " + to + " are " + distanceKm + " km apart; a route needs at least "
                + minimumKm + " km");
    }
}
