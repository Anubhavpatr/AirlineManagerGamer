package com.airlinemanager.network.application.port.in;

import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.PlayerId;

/**
 * What a route from the player's hub {@code from} to {@code to} would cost now. Opening it computes
 * the price again under the hub lock; it differs only if another route at the hub was requested in between.
 *
 * @throws com.airlinemanager.network.domain.exception.SameAirportException          {@code network.same_airport}
 * @throws com.airlinemanager.network.domain.exception.HubRequiredException          {@code network.hub_required}
 * @throws com.airlinemanager.network.domain.exception.TooCloseException             {@code network.too_close}
 * @throws com.airlinemanager.network.domain.exception.AirportNotFoundException      {@code network.airport_not_found}
 * @throws com.airlinemanager.network.domain.exception.AirportsUnavailableException {@code network.airports_unavailable}
 */
public interface QuoteRouteQuery {

    RouteQuoteView quote(PlayerId playerId, Iata from, Iata to);
}
