package com.airlinemanager.network.application.port.in;

import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.PlayerId;

import java.util.Objects;

/** A player buys a hub at {@code iata}. The player id comes from the token. */
public record BuyHubCommand(PlayerId playerId, Iata iata) {

    public BuyHubCommand {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(iata, "iata");
    }
}
