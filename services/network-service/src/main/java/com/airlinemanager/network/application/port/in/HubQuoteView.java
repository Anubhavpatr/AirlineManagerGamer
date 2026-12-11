package com.airlinemanager.network.application.port.in;

import com.airlinemanager.network.domain.model.Iata;

/**
 * What a hub at {@code iata} would cost the player now.
 *
 * @param price     whole CASH units; 0 when {@code free}
 * @param free      {@code true} for the player's first hub
 * @param hubsOwned the player's pending and active hubs
 */
public record HubQuoteView(Iata iata, long price, boolean free, int hubsOwned) {
}
