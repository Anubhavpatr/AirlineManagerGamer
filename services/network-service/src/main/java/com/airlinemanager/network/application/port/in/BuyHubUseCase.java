package com.airlinemanager.network.application.port.in;

/**
 * Buys a hub. The player's first hub is free and {@code ACTIVE} at once; a later one asks the wallet
 * for its price and is {@code PENDING_PAYMENT} until the wallet answers (ADR 0015).
 *
 * @throws com.airlinemanager.network.domain.exception.AirportNotFoundException      {@code network.airport_not_found}
 * @throws com.airlinemanager.network.domain.exception.HubAlreadyExistsException     {@code network.hub_exists}
 * @throws com.airlinemanager.network.domain.exception.AirportsUnavailableException {@code network.airports_unavailable}
 */
public interface BuyHubUseCase {

    HubView buy(BuyHubCommand command);
}
