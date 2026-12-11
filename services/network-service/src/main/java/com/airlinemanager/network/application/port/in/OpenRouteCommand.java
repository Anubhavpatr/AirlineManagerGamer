package com.airlinemanager.network.application.port.in;

import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.PlayerId;

import java.util.Objects;

/** A player asks to open a route from {@code from} to {@code to}. The player id comes from the token. */
public record OpenRouteCommand(PlayerId playerId, Iata from, Iata to) {

    public OpenRouteCommand {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
    }
}
