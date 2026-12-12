package com.airlinemanager.network.application.port.in;

import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.PlayerId;

import java.util.Objects;

/** A player asks for an audit of the route from their hub {@code from} to {@code to}. */
public record RequestAuditCommand(PlayerId playerId, Iata from, Iata to) {

    public RequestAuditCommand {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
    }
}
