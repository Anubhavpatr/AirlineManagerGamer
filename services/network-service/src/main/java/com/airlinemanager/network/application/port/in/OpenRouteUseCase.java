package com.airlinemanager.network.application.port.in;

/**
 * Requests a new route from one of the player's active hubs and asks the wallet for its price (the
 * gross price minus the hub's discount, ADR 0015). The route is {@code PENDING_PAYMENT} until the
 * wallet answers (or the payment times out).
 *
 * @throws com.airlinemanager.network.domain.exception.HubRequiredException          {@code network.hub_required}
 * @throws com.airlinemanager.network.domain.exception.TooCloseException             {@code network.too_close}
 * @throws com.airlinemanager.network.domain.exception.SameAirportException          {@code network.same_airport}
 * @throws com.airlinemanager.network.domain.exception.AirportNotFoundException      {@code network.airport_not_found}
 * @throws com.airlinemanager.network.domain.exception.RouteAlreadyExistsException   {@code network.route_exists}
 * @throws com.airlinemanager.network.domain.exception.AirportsUnavailableException {@code network.airports_unavailable}
 */
public interface OpenRouteUseCase {

    RouteView open(OpenRouteCommand command);
}
